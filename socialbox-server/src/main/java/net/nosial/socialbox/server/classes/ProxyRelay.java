/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.HttpRoute;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.TicketProof;
import net.nosial.socialbox.classes.protocol.ReplayWindow;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.proxy.ProxyTicket;
import net.nosial.socialbox.objects.server.DnsRecord;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.transport.TicketedRequest;
import net.nosial.socialbox.server.objects.SessionRow;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaders;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import net.nosial.socialbox.classes.encoding.Base64Url;

import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class ProxyRelay
{
    private static final Set<HttpRoute> ROUTES = Arrays.stream(HttpRoute.values())
            .filter(route -> !"proxy".equals(route.getMode()))
            .collect(Collectors.toUnmodifiableSet());
    private static final Set<String> FORWARDED = Set.of("content-type", "accept", "range", "content-range", "retry-after", "etag");
    private static final Set<String> RELAY_HEADERS = Stream.of(HttpHeader.PROXY_TICKET, HttpHeader.PROXY_REQUEST, HttpHeader.PROXY_BODY_HASH, HttpHeader.PROXY_PROOF,
            HttpHeader.PROXY_PATH, HttpHeader.PROXY_MODE, HttpHeader.MODE, HttpHeader.PEER).map(header -> header.getName().toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private static final int TICKET_LENGTH = 32;
    private static final Cache<String, Tunnel> TICKETS = Caffeine.newBuilder().maximumSize(1_000_000)
            .expireAfterWrite(ProtocolConstant.PROXY_TICKET_LIFETIME.getValue(), TimeUnit.MILLISECONDS).build();

    /**
     * What a ticket opens, which is the session it belongs to, the target, where it is and which
     * requests it already carried.
     */
    private record Tunnel(UUID session, UUID account, String domain, String endpoint, long expires, boolean anonymous, byte[] ticket, ReplayWindow requests)
    {
    }

    /**
     * Opens a tunnel for a session to another Socialbox server.
     *
     * @param session The session, a local account's.
     * @param requested The target domain, in any case.
     * @param anonymous Whether the tunneled session is anonymous; its forwards then carry no attestation.
     * @return The ticket.
     */
    public static ProxyTicket open(SessionRow session, String requested, boolean anonymous)
    {
        String domain = requested == null ? null : requested.toLowerCase(Locale.ROOT).replaceAll("\\.$", "");
        if(session.getAccountUuid() == null || domain == null || domain.equals(ServerIdentity.getDomain()))
        {
            throw new SocialboxException(StandardError.PROXY_REFUSED, "The proxy tunnels to other servers only");
        }

        DnsRecord record;
        try
        {
            record = Federation.resolveDomain(domain);
            OutboundGuard.requirePublic(record.host());
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            throw new SocialboxException(StandardError.PROXY_REFUSED, "The proxy cannot reach " + domain + ": " + e.getMessage(), e);
        }

        byte[] ticket = Cryptography.randomBytes(TICKET_LENGTH);
        long expires = System.currentTimeMillis() + ProtocolConstant.PROXY_TICKET_LIFETIME.getValue();
        TICKETS.put(HexFormat.of().formatHex(TicketProof.id(ticket)), new Tunnel(session.getUuid(), session.getAccountUuid(), domain,
                record.getEndpoint(TransportType.HTTP), expires, anonymous, ticket, new ReplayWindow(0, ProtocolConstant.REPLAY_WINDOW.getInt())));
        return new ProxyTicket(ticket, domain, expires, record.keys().stream().map(HostKeyFingerprint::fingerprint).toList());
    }

    /**
     * Lets a tunneled request through that proves its ticket and has a new number, which it takes. Runs before any of the
     * body is read and never waits.
     *
     * @param request What the request says.
     * @throws SocialboxException With PROXY_TICKET_INVALID if it does not hold.
     */
    public static void admit(TicketedRequest request)
    {
        Tunnel tunnel = TICKETS.getIfPresent(HexFormat.of().formatHex(request.id()));
        if(tunnel == null || !request.isProvenBy(tunnel.ticket()) || !tunnel.requests().accept(request.number()))
        {
            throw new SocialboxException(StandardError.PROXY_TICKET_INVALID, "The proxy ticket is unknown, or the request does not prove it");
        }
    }

    /**
     * Forwards one tunneled request that was let through ({@link #admit}).
     *
     * @param method The request's method.
     * @param headers Its headers, with the ticket and the target path.
     * @param body Its body.
     * @return The target's answer, as is.
     */
    public static FullHttpResponse forward(HttpMethod method, HttpHeaders headers, byte[] body)
    {
        Tunnel tunnel = tunnel(headers.get(HttpHeader.PROXY_TICKET.getName()));
        String bodyHash = headers.get(HttpHeader.PROXY_BODY_HASH.getName());
        if(!Arrays.equals(bodyHash == null ? TicketProof.emptyHash() : Base64Url.decode(bodyHash), Cryptography.hash(body == null ? new byte[0] : body)))
        {
            throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "The body is not the one the proof covers");
        }

        String path = headers.get(HttpHeader.PROXY_PATH.getName());
        String mode = headers.get(HttpHeader.PROXY_MODE.getName());
        HttpRoute route = path == null ? null : HttpRoute.match(method.name(), path, mode);
        if(route == null || !ROUTES.contains(route))
        {
            throw new SocialboxException(StandardError.PROXY_REFUSED, "The proxy forwards the protocol's own requests only");
        }

        RateLimiter.acquire("proxy/" + tunnel.account(), RateLimiter.scaled(6_000), 60);
        URI target = URI.create(tunnel.endpoint() + path);
        try
        {
            OutboundGuard.requirePublic(target.getHost());
        }
        catch(SocialboxException e)
        {
            throw new SocialboxException(StandardError.PROXY_REFUSED, "The proxy cannot reach " + tunnel.domain() + ": " + e.getMessage(), e);
        }

        HttpRequest.Builder request = HttpRequest.newBuilder(target);
        for(Map.Entry<String, String> header : headers)
        {
            String name = header.getKey().toLowerCase(Locale.ROOT);
            boolean own = HttpHeader.isProtocolHeader(name) && !RELAY_HEADERS.contains(name);
            if(own || FORWARDED.contains(name))
            {
                request.header(header.getKey(), header.getValue());
            }
        }

        if(route.getMode() != null)
        {
            request.header(HttpHeader.MODE.getName(), route.getMode());
        }

        if(!tunnel.anonymous())
        {
            request.header(HttpHeader.PEER.getName(), PeerAttestations.attest(tunnel.domain(), tunnel.account(), method.name(), path,
                    route == HttpRoute.DATA_GET ? null : body));
        }

        long timeout = Math.max(15_000L, Configuration.getUpdatesConfiguration().maxWait() + 5_000L);
        request.timeout(Duration.ofMillis(timeout)).method(method.name(), body == null || body.length == 0 ? HttpRequest.BodyPublishers.noBody() :
                HttpRequest.BodyPublishers.ofByteArray(body));
        HttpResponse<InputStream> answer;
        byte[] answerBody;
        try
        {
            answer = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            long max = ProtocolConstant.MAX_FRAME_SIZE.getValue();
            try(InputStream stream = answer.body())
            {
                answerBody = stream.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, max + 1));
            }

            if(answerBody.length > max)
            {
                throw new SocialboxException(StandardError.PROXY_REFUSED, tunnel.domain() + " answered with more than a frame");
            }
        }
        catch(IOException e)
        {
            throw new SocialboxException(StandardError.SERVER_UNAVAILABLE, "The proxy could not reach " + tunnel.domain(), e);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new SocialboxException(StandardError.SERVER_UNAVAILABLE, "Interrupted", e);
        }

        FullHttpResponse response = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.valueOf(answer.statusCode()),
                Unpooled.wrappedBuffer(answerBody));
        answer.headers().map().forEach((name, values) ->
        {
            String lower = name.toLowerCase(Locale.ROOT);
            if(HttpHeader.isProtocolHeader(lower) || FORWARDED.contains(lower))
            {
                values.forEach(value -> response.headers().add(name, value));
            }
        });
        return response;
    }

    /**
     * Resolves a proxy ticket's identifier to its active tunnel.
     *
     * @param encoded The base64url-encoded identifier.
     * @return The tunnel opened by the ticket.
     * @throws SocialboxException If the ticket is missing, malformed, unknown, expired, or belongs to a closed, expired, or missing session.
     */
    private static Tunnel tunnel(String encoded)
    {
        String id = encoded == null ? "" : HexFormat.of().formatHex(Base64Url.decode(encoded));
        Tunnel tunnel = TICKETS.getIfPresent(id);
        if(tunnel == null || tunnel.expires() < System.currentTimeMillis())
        {
            throw new SocialboxException(StandardError.PROXY_TICKET_INVALID, "Unknown or expired proxy ticket");
        }

        SessionRow session = SessionManager.getSession(tunnel.session());
        if(session == null || session.isClosed() || SessionManager.isExpired(session))
        {
            TICKETS.invalidate(id);
            throw new SocialboxException(StandardError.PROXY_TICKET_INVALID, "The ticket's session is gone");
        }

        return tunnel;
    }
}
