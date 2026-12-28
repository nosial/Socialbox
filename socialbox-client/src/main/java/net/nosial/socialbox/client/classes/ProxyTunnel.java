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

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.TicketProof;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.HttpRoute;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.proxy.ProxyTicket;
import net.nosial.socialbox.objects.server.DnsRecord;

import java.net.URI;
import java.net.http.HttpRequest;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

public final class ProxyTunnel
{
    private static final long RENEW_BEFORE = 60_000L;

    private final SocialboxClient home;
    private final String domain;
    private final Supplier<DnsRecord> record;
    private volatile Numbered ticket;
    private final boolean anonymous;

    /**
     * Holds a proxy ticket, the session UUID it was opened under, and the number of requests made with it.
     *
     * @param ticket The proxy ticket.
     * @param sessionUuid The session UUID.
     * @param requests The number of requests made with the ticket.
     */
    private record Numbered(ProxyTicket ticket, UUID sessionUuid, AtomicLong requests)
    {
    }

    /**
     * Creates a tunnel.
     *
     * @param home The account's connected client of its home server.
     * @param domain The target domain.
     * @param record Finds the target's DNS record from this device.
     * @param anonymous Whether the tunneled session is anonymous, so its forwards carry no attestation.
     */
    public ProxyTunnel(SocialboxClient home, String domain, Supplier<DnsRecord> record, boolean anonymous)
    {
        this.record = record;
        this.home = home;
        this.domain = domain;
        this.anonymous = anonymous;
    }

    /**
     * Returns the target domain.
     *
     * @return The domain.
     */
    public String getDomain()
    {
        return this.domain;
    }

    /**
     * Starts a request for a target route through the tunnel. It goes to the home server's {@code /} in mode
     * {@code proxy}, with a proof of the ticket (renewed when it is about to expire), the target's path and the
     * target's mode.
     *
     * @param route The target's route.
     * @param body The body the caller sends, null for none.
     * @return The request builder; the caller sets the method and body.
     */
    public HttpRequest.Builder request(HttpRoute route, byte[] body)
    {
        Numbered current = this.ticket();
        byte[] ticket = current.ticket().ticket();
        long number = current.requests().incrementAndGet();
        byte[] bodyHash = body == null ? TicketProof.emptyHash() : Cryptography.hash(body);
        String base = this.home.getServer().record().getEndpoint(TransportType.HTTP);
        base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + HttpRoute.PROXY_POST.getPath()))
                .header(HttpHeader.MODE.getName(), HttpRoute.PROXY_POST.getMode())
                .header(HttpHeader.PROXY_TICKET.getName(), Base64Url.encode(TicketProof.id(ticket)))
                .header(HttpHeader.PROXY_REQUEST.getName(), Long.toString(number))
                .header(HttpHeader.PROXY_BODY_HASH.getName(), Base64Url.encode(bodyHash))
                .header(HttpHeader.PROXY_PROOF.getName(), Base64Url.encode(TicketProof.compute(ticket, route.getMethod(), route.getMode(), route.getPath(), number, 0,
                        null, body == null ? 0 : body.length, bodyHash)))
                .header(HttpHeader.PROXY_PATH.getName(), route.getPath());
        if(route.getMode() != null)
        {
            builder.header(HttpHeader.PROXY_MODE.getName(), route.getMode());
        }

        return builder;
    }

    /**
     * Returns a valid proxy ticket for the tunnel target domain, renewing the cached ticket when it is missing or close to
     * expiration.
     *
     * @return The current valid proxy ticket.
     */
    private Numbered ticket()
    {
        Numbered current = this.ticket;
        if(this.isDue(current))
        {
            synchronized(this)
            {
                current = this.ticket;
                if(this.isDue(current))
                {
                    // Read first, so a renewal meanwhile only opens one ticket too many
                    UUID session = this.home.getSessionUuid();
                    ProxyTicket opened = this.home.call(StandardMethod.PROXY_OPEN, Map.of("domain", this.domain, "anonymous", this.anonymous), ProxyTicket.class);
                    this.requireSameDomain(opened);
                    current = new Numbered(opened, session, new AtomicLong());
                    this.ticket = current;
                }
            }
        }

        return current;
    }

    /**
     * Returns whether the cached ticket is missing or close to expiration, or was opened under a different session.
     *
     * @param current The cached ticket.
     * @return True if it is due for renewal.
     */
    private boolean isDue(Numbered current)
    {
        return current == null || current.ticket().expires() - System.currentTimeMillis() < RENEW_BEFORE || !Objects.equals(current.sessionUuid(), this.home.getSessionUuid());
    }

    /**
     * Requires that the home server's DNS record for the target domain finds the same host keys as this device, so the
     * home server does not proxy to a different host than this device expects.
     *
     * @param opened The proxy ticket just opened.
     */
    private void requireSameDomain(ProxyTicket opened)
    {
        List<byte[]> found = opened.keys() == null ? List.of() : opened.keys();
        if(this.record.get().keys().stream().noneMatch(key -> found.stream().anyMatch(other -> Arrays.equals(key.fingerprint(), other))))
        {
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, String.format("The home server finds other host keys for %s than this device", this.domain));
        }
    }
}
