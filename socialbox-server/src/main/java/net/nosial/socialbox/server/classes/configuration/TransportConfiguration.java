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

package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.server.classes.Configuration;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The {@code transport} section. Every enabled transport (TCP, WebSocket and HTTP, and HTTP/3 on the same port number over UDP) is served on the one port; the
 * server detects each connection's protocol from its first bytes, and the DNS record only names the public host and
 * port. A connection using a disabled transport is answered with a TRANSPORT_DISABLED error in its own protocol.
 *
 * @param bindAddress The address to listen on.
 * @param port The port to listen on, 443 with TLS and 80 without unless configured.
 * @param publicHost The host clients connect to, published in DNS (the instance domain when empty).
 * @param publicPort The port clients connect to, published in DNS (the listening port when 0, or 443 when only a reverse proxy has TLS).
 * @param publicTls Whether a reverse proxy handles TLS for this server, so DNS says TLS without a certificate here.
 * @param enabled The enabled transports.
 * @param tlsCertificate A PEM certificate chain enabling TLS, empty for plaintext.
 * @param tlsPrivateKey The PEM private key of the certificate.
 * @param maxConnections The most connections open at once; further connections are closed at once.
 * @param maxConnectionsPerAddress The most connections open at once from one IP address.
 * @param maxInFlight The most requests of one connection processed at once; the server stops reading from a
 *                    connection that reaches it until requests finish.
 * @param sniffTimeout How long a new connection has to send its first bytes, in milliseconds.
 * @param idleTimeout How long a connection may stay silent, in milliseconds. A silent streaming connection is pinged first
 *                    and closed if it still sends nothing.
 * @param writeStallTimeout How long a connection may fail to read what the server sends before it is closed, in
 *                          milliseconds.
 * @param maxRequests The most envelopes the whole server processes at once; past it requests are shed with
 *                    {@code SERVER_UNAVAILABLE} and a {@code retry_after} (long polls do not count while they wait).
 * @param admissionWait How long a request may wait for a free slot before it is shed, in milliseconds.
 * @param maxConnectionsPerPeer The most connections open at once from the address of a peer server that forwards
 *                              attested requests for its users.
 * @param trustedProxies This server's reverse proxies, whose forwarding headers name the real client, each a base address
 *                       and its mask.
 */
public record TransportConfiguration(String bindAddress, int port, String publicHost, int publicPort, boolean publicTls, Set<TransportType> enabled,
                                     String tlsCertificate, String tlsPrivateKey, int maxConnections, int maxConnectionsPerAddress,
                                     int maxInFlight, long sniffTimeout, long idleTimeout, long writeStallTimeout,
                                     int maxRequests, long admissionWait, int maxConnectionsPerPeer, List<byte[][]> trustedProxies)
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
        if(!tls && !(Configuration.getString("transport.tls_certificate") + Configuration.getString("transport.tls_private_key")).isEmpty())
        {
            throw new IllegalStateException("transport.tls_certificate and transport.tls_private_key must both be set, or neither");
        }

        int port = Configuration.getInt("transport.port", 0, 65_535);
        if(port == 0)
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
                Configuration.getInt("transport.public_port", 0, 65_535), Configuration.getBoolean("transport.public_tls"), enabled,
                Configuration.getString("transport.tls_certificate"), Configuration.getString("transport.tls_private_key"), Configuration.getInt("transport.max_connections", 1, Integer.MAX_VALUE),
                Configuration.getInt("transport.max_connections_per_address", 1, Integer.MAX_VALUE), Configuration.getInt("transport.max_in_flight", 1, Integer.MAX_VALUE),
                Configuration.getLong("transport.sniff_timeout", 1_000, 300_000), Configuration.getLong("transport.idle_timeout", 30_000, 86_400_000),
                Configuration.getLong("transport.write_stall_timeout", 1_000, 3_600_000),
                Configuration.getInt("transport.max_requests", 16, Integer.MAX_VALUE), Configuration.getLong("transport.admission_wait", 0, 30_000),
                Configuration.getInt("transport.max_connections_per_peer", 1, Integer.MAX_VALUE), RateLimitsConfiguration.networks("transport.trusted_proxies"));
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
     * Returns whether clients connect with TLS, as published in DNS.
     *
     * @return True if this server or its reverse proxy handles TLS.
     */
    public boolean isTlsPublished()
    {
        return this.publicTls || this.isTlsEnabled();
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
        if(this.publicPort > 0)
        {
            return this.publicPort;
        }

        return this.publicTls && !this.isTlsEnabled() ? Protocol.HTTPS_PORT : this.port;
    }
}
