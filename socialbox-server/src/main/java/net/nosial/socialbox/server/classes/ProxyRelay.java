package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.HttpRoute;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.proxy.ProxyTicket;
import net.nosial.socialbox.objects.server.DnsRecord;
import net.nosial.socialbox.server.classes.managers.SessionManager;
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
    private static final Set<String> RELAY_HEADERS = Stream.of(HttpHeader.PROXY_TICKET, HttpHeader.PROXY_PATH, HttpHeader.PROXY_MODE,
            HttpHeader.MODE, HttpHeader.PEER).map(header -> header.getName().toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private static final int TICKET_LENGTH = 32;
    private static final Cache<String, Tunnel> TICKETS = Caffeine.newBuilder().maximumSize(1_000_000)
            .expireAfterWrite(ServerLimit.PROXY_TICKET_LIFETIME.getMaximum(), TimeUnit.MILLISECONDS).build();

    /**
     * What a ticket opens, which is the session it belongs to, the target and where it is.
     */
    private record Tunnel(UUID session, UUID account, String domain, String endpoint, long expires, boolean anonymous)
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
        long expires = System.currentTimeMillis() + Configuration.getLimitsConfiguration().get(ServerLimit.PROXY_TICKET_LIFETIME);
        TICKETS.put(key(ticket), new Tunnel(session.getUuid(), session.getAccountUuid(), domain,
                record.getEndpoint(TransportType.HTTP), expires, anonymous));
        return new ProxyTicket(ticket, domain, expires);
    }

    /**
     * Forwards one tunneled request.
     *
     * @param method The request's method.
     * @param headers Its headers, with the ticket and the target path.
     * @param body Its body.
     * @return The target's answer, as is.
     */
    public static FullHttpResponse forward(HttpMethod method, HttpHeaders headers, byte[] body)
    {
        Tunnel tunnel = tunnel(headers.get(HttpHeader.PROXY_TICKET.getName()));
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

        long timeout = Math.max(15_000L, Configuration.getEventsConfiguration().maxWait() * 1000L + 5_000L);
        request.timeout(Duration.ofMillis(timeout)).method(method.name(), body == null || body.length == 0 ? HttpRequest.BodyPublishers.noBody() :
                HttpRequest.BodyPublishers.ofByteArray(body));
        HttpResponse<InputStream> answer;
        byte[] answerBody;
        try
        {
            answer = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            long max = ServerProperty.MAX_FRAME_SIZE.getMaximum();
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
     * Resolves an encoded proxy ticket to its active tunnel.
     *
     * @param encoded The base64url-encoded ticket to resolve.
     * @return The tunnel opened by the ticket.
     * @throws SocialboxException If the ticket is missing, malformed, unknown, expired, or belongs to a closed, expired, or missing session.
     */
    private static Tunnel tunnel(String encoded)
    {
        byte[] ticket;
        try
        {
            ticket = encoded == null ? null : Base64Url.decode(encoded.strip());
        }
        catch(IllegalArgumentException e)
        {
            ticket = null;
        }

        Tunnel tunnel = ticket == null || ticket.length != TICKET_LENGTH ? null : TICKETS.getIfPresent(key(ticket));
        if(tunnel == null || tunnel.expires() < System.currentTimeMillis())
        {
            throw new SocialboxException(StandardError.PROXY_TICKET_INVALID, "Unknown or expired proxy ticket");
        }

        SessionRow session = SessionManager.getSession(tunnel.session());
        if(session == null || session.isClosed() || SessionManager.isExpired(session))
        {
            TICKETS.invalidate(key(ticket));
            throw new SocialboxException(StandardError.PROXY_TICKET_INVALID, "The ticket's session is gone");
        }

        return tunnel;
    }

    /**
     * Computes the hexadecimal hash key used to identify a ticket.
     *
     * @param ticket The raw ticket bytes to hash.
     * @return The hexadecimal hash of the ticket.
     */
    private static String key(byte[] ticket)
    {
        return Cryptography.hashHex(ticket);
    }
}
