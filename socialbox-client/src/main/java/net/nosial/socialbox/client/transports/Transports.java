package net.nosial.socialbox.client.transports;

import net.nosial.socialbox.client.interfaces.TransportInterface;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;

public final class Transports
{
    /**
     * Opens a transport to an endpoint.
     *
     * @param type The transport type.
     * @param endpoint The endpoint, as {@code DnsRecord.getEndpoint(type)} returns it.
     * @return The open transport.
     * @throws SocialboxException If the transport cannot be opened.
     */
    public static TransportInterface open(TransportType type, String endpoint)
    {
        return switch(type)
        {
            case TCP -> new TcpTransport(endpoint);
            case WEBSOCKET -> new WebSocketTransport(endpoint);
            case HTTP -> new HttpTransport(endpoint);
            case HTTP3 -> new HttpTransport(endpoint, null, TransportType.HTTP3);
        };
    }
}
