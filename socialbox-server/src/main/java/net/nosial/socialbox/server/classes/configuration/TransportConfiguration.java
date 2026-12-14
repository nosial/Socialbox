package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.server.classes.Configuration;

import java.util.EnumSet;
import java.util.Set;

/**
 * The {@code transport} section. Every enabled transport (TCP, WebSocket and HTTP, and HTTP/3 on the same port number over UDP) is served on the one port; the
 * server detects each connection's protocol from its first bytes, and the DNS record only names the public host and
 * port. A connection using a disabled transport is answered with a TRANSPORT_DISABLED error in its own protocol.
 *
 * @param bindAddress The address to listen on.
 * @param port The port to listen on, 443 with TLS and 80 without unless configured.
 * @param publicHost The host clients connect to, published in DNS (the instance domain when empty).
 * @param publicPort The port clients connect to, published in DNS (the listening port when 0, e.g. behind NAT).
 * @param enabled The enabled transports.
 * @param tlsCertificate A PEM certificate chain enabling TLS, empty for plaintext.
 * @param tlsPrivateKey The PEM private key of the certificate.
 * @param maxConnections The most connections open at once; further connections are closed at once.
 * @param maxConnectionsPerAddress The most connections open at once from one IP address.
 * @param maxInFlight The most requests of one connection processed at once; the server stops reading from a
 *                    connection that reaches it until requests finish.
 * @param sniffTimeout Seconds a new connection has to send its first bytes.
 * @param idleTimeout Seconds a connection may stay silent. A silent streaming connection is pinged first and closed
 *                    if it still sends nothing.
 * @param writeStallTimeout Seconds a connection may fail to read what the server sends before it is closed.
 * @param handshakesPerMinute How many handshakes one IP address may start per minute; each costs the server a key
 *                            agreement and a signature.
 * @param maxRequests The most envelopes the whole server processes at once; past it requests are shed with
 *                    {@code SERVER_UNAVAILABLE} and a {@code retry_after} (long polls do not count while they wait).
 * @param admissionWait How long a request may wait for a free slot before it is shed, in milliseconds.
 * @param maxConnectionsPerPeer The most connections open at once from the address of a peer server that forwards
 *                              attested requests for its users (section 10.4).
 */
public record TransportConfiguration(String bindAddress, int port, String publicHost, int publicPort, Set<TransportType> enabled,
                                     String tlsCertificate, String tlsPrivateKey, int maxConnections, int maxConnectionsPerAddress,
                                     int maxInFlight, int sniffTimeout, int idleTimeout, int writeStallTimeout,
                                     int handshakesPerMinute, int maxRequests, long admissionWait, int maxConnectionsPerPeer)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static TransportConfiguration load()
    {
        // Without a configured port the server listens on the standard web port, like any website
        boolean tls = !Configuration.getString("transport.tls_certificate").isEmpty() && !Configuration.getString("transport.tls_private_key").isEmpty();
        int port = Configuration.getInt("transport.port");
        if(port <= 0 || port > 65535)
        {
            port = tls ? Protocol.HTTPS_PORT : Protocol.HTTP_PORT;
        }

        Set<TransportType> enabled = EnumSet.noneOf(TransportType.class);
        for(TransportType transport : TransportType.values())
        {
            String key = "transport." + (transport == TransportType.WEBSOCKET ? "websocket" : transport.getName()) + "_enabled";
            // QUIC always has TLS, so HTTP/3 needs the certificate
            if(Configuration.getBoolean(key) && (transport != TransportType.HTTP3 || tls))
            {
                enabled.add(transport);
            }
        }

        if(enabled.isEmpty())
        {
            throw new IllegalStateException("At least one transport must be enabled");
        }

        return new TransportConfiguration(Configuration.getString("transport.bind_address"), port, Configuration.getString("transport.public_host"),
                Math.max(0, Configuration.getInt("transport.public_port")), enabled, Configuration.getString("transport.tls_certificate"),
                Configuration.getString("transport.tls_private_key"), Math.max(1, Configuration.getInt("transport.max_connections")),
                Math.max(1, Configuration.getInt("transport.max_connections_per_address")), Math.max(1, Configuration.getInt("transport.max_in_flight")),
                Math.max(1, Configuration.getInt("transport.sniff_timeout")), Math.max(30, Configuration.getInt("transport.idle_timeout")),
                Math.max(1, Configuration.getInt("transport.write_stall_timeout")), Math.max(1, Configuration.getInt("transport.handshakes_per_minute")),
                Math.max(16, Configuration.getInt("transport.max_requests")), Math.clamp(Configuration.getLong("transport.admission_wait"), 0, 30_000),
                Math.max(1, Configuration.getInt("transport.max_connections_per_peer")));
    }

    /**
     * Returns whether TLS is configured.
     *
     * @return True if a certificate and key are configured.
     */
    public boolean isTlsEnabled()
    {
        return !this.tlsCertificate.isEmpty() && !this.tlsPrivateKey.isEmpty();
    }

    /**
     * Returns the host published in DNS.
     *
     * @param domain The instance domain, used when no public host is configured.
     * @return The host.
     */
    public String getPublishedHost(String domain)
    {
        return this.publicHost.isEmpty() ? domain : this.publicHost;
    }

    /**
     * Returns the port published in DNS.
     *
     * @return The port.
     */
    public int getPublishedPort()
    {
        return this.publicPort > 0 ? this.publicPort : this.port;
    }
}
