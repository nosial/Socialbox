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

package net.nosial.socialbox.server.classes.transport;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.codec.quic.QuicChannel;
import io.netty.handler.codec.quic.QuicStreamChannel;
import io.netty.util.AttributeKey;
import net.nosial.socialbox.server.classes.PeerAttestations;
import net.nosial.socialbox.server.classes.RateLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@ChannelHandler.Sharable
public final class ConnectionGuard extends ChannelInboundHandlerAdapter
{
    private static final Logger log = LoggerFactory.getLogger(ConnectionGuard.class);
    private static final AttributeKey<InetAddress> COUNTED = AttributeKey.valueOf("sb-counted-address");

    private static final AtomicInteger OPEN = new AtomicInteger();

    private final int maxConnections;
    private final int maxConnectionsPerAddress;
    private final int maxConnectionsPerPeer;
    private final AtomicInteger connections;
    private final Map<InetAddress, AtomicInteger> perAddress;

    /**
     * Creates the guard.
     *
     * @param maxConnections The most connections open at once.
     * @param maxConnectionsPerAddress The most connections open at once from one IP address.
     * @param maxConnectionsPerPeer The most connections open at once from an attested peer server's address.
     */
    public ConnectionGuard(int maxConnections, int maxConnectionsPerAddress, int maxConnectionsPerPeer)
    {
        this.maxConnections = maxConnections;
        this.maxConnectionsPerAddress = maxConnectionsPerAddress;
        this.maxConnectionsPerPeer = maxConnectionsPerPeer;
        this.connections = new AtomicInteger();
        this.perAddress = new ConcurrentHashMap<>();
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) throws Exception
    {
        InetAddress address = remoteOf(ctx.channel());
        ctx.channel().attr(COUNTED).set(address);
        OPEN.incrementAndGet();
        boolean admitted = this.connections.incrementAndGet() <= this.maxConnections;
        if(address != null)
        {
            int[] open = {0};
            this.perAddress.compute(address, (key, count) ->
            {
                AtomicInteger counter = count == null ? new AtomicInteger() : count;
                open[0] = counter.incrementAndGet();
                return counter;
            });
            admitted &= open[0] <= this.limitOf(address);
        }

        if(!admitted)
        {
            log.debug("Refusing a connection from {}: connection limit reached", address);
            ctx.close();
            return;
        }

        super.channelActive(ctx);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception
    {
        this.connections.decrementAndGet();
        OPEN.decrementAndGet();
        InetAddress address = ctx.channel().attr(COUNTED).get();
        if(address != null)
        {
            this.perAddress.computeIfPresent(address, (key, count) -> count.decrementAndGet() <= 0 ? null : count);
        }

        super.channelInactive(ctx);
    }

    /**
     * Returns how many connections the server has open.
     *
     * @return The count.
     */
    public static int openConnections()
    {
        return OPEN.get();
    }

    /**
     * Returns how many connections an address may have open.
     *
     * @param address The address.
     * @return The limit, higher for attested servers and none for exempt addresses and trusted proxies.
     */
    private int limitOf(InetAddress address)
    {
        if(RateLimiter.isExempt(address) || RateLimiter.isTrustedProxy(address))
        {
            return Integer.MAX_VALUE;
        }

        return PeerAttestations.peerOf(address) != null ? this.maxConnectionsPerPeer : this.maxConnectionsPerAddress;
    }

    /**
     * Returns the IP address a channel talks to. A QUIC stream talks to its connection's current address.
     *
     * @param channel A TCP connection, a QUIC connection or a QUIC stream.
     * @return The IP address, null if unknown.
     */
    public static InetAddress remoteOf(Channel channel)
    {
        SocketAddress remote = channel instanceof QuicStreamChannel stream ? stream.parent().remoteSocketAddress() :
                channel instanceof QuicChannel connection ? connection.remoteSocketAddress() : channel.remoteAddress();
        return remote instanceof InetSocketAddress socket ? socket.getAddress() : null;
    }
}
