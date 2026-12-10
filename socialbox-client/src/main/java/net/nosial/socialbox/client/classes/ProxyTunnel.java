package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.HttpRoute;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.proxy.ProxyTicket;

import java.net.URI;
import java.net.http.HttpRequest;
import java.util.Map;

public final class ProxyTunnel
{
    private static final long RENEW_BEFORE = 60_000L;

    private final SocialboxClient home;
    private final String domain;
    private volatile ProxyTicket ticket;
    private final boolean anonymous;

    /**
     * Creates a tunnel.
     *
     * @param home The account's connected client of its home server.
     * @param domain The target domain.
     * @param anonymous Whether the tunneled session is anonymous, so its forwards carry no attestation.
     */
    public ProxyTunnel(SocialboxClient home, String domain, boolean anonymous)
    {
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
     * {@code proxy}, with the ticket (renewed when it is about to expire), the target's path and the target's mode.
     *
     * @param route The target's route.
     * @return The request builder; the caller sets the method and body.
     */
    public HttpRequest.Builder request(HttpRoute route)
    {
        String base = this.home.getServer().record().getEndpoint(TransportType.HTTP);
        base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + HttpRoute.PROXY_POST.getPath()))
                .header(HttpHeader.MODE.getName(), HttpRoute.PROXY_POST.getMode())
                .header(HttpHeader.PROXY_TICKET.getName(), Base64Url.encode(this.ticket().ticket()))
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
    private ProxyTicket ticket()
    {
        ProxyTicket current = this.ticket;
        if(current == null || current.expires() - System.currentTimeMillis() < RENEW_BEFORE)
        {
            synchronized(this)
            {
                current = this.ticket;
                if(current == null || current.expires() - System.currentTimeMillis() < RENEW_BEFORE)
                {
                    current = this.home.call(StandardMethod.PROXY_OPEN, Map.of("domain", this.domain, "anonymous", this.anonymous), ProxyTicket.class);
                    this.ticket = current;
                }
            }
        }

        return current;
    }
}
