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

package net.nosial.socialbox.server.abstracts;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import net.nosial.socialbox.classes.protocol.Frames;
import net.nosial.socialbox.enums.FrameType;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.rpc.SessionRpc;
import net.nosial.socialbox.server.classes.configuration.TransportConfiguration;
import net.nosial.socialbox.server.classes.transport.HttpRequestHandler;
import net.nosial.socialbox.server.classes.transport.StreamingConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The shared handler of the streaming transports, which differ only in how a frame arrives. Each received frame is
 * handed to the connection, which processes it on a virtual thread, so requests on one connection run concurrently
 * and may be answered out of order. A connection that stays silent for the idle timeout is pinged, and closed if it
 * stays silent for another timeout.
 *
 * @param <I> The inbound message type of the transport.
 */
public abstract class AbstractStreamingHandler<I> extends SimpleChannelInboundHandler<I>
{
    private static final Logger log = LoggerFactory.getLogger(AbstractStreamingHandler.class);

    private final TransportType transport;
    private StreamingConnection connection;
    private boolean pinged;

    /**
     * Creates the handler.
     *
     * @param transport The transport.
     */
    protected AbstractStreamingHandler(TransportType transport)
    {
        this.transport = transport;
    }

    /**
     * Returns the frame bytes of a message.
     *
     * @param message The message.
     * @return The frame bytes ({@code type || payload}).
     */
    protected abstract byte[] frame(I message);

    @Override
    public void handlerAdded(ChannelHandlerContext ctx)
    {
        TransportConfiguration configuration = Configuration.getTransportConfiguration();
        this.connection = new StreamingConnection(ctx.channel(), this.transport, configuration.maxInFlight(),
                configuration.writeStallTimeout());
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, I message)
    {
        this.pinged = false;
        this.connection.receive(this.frame(message));
    }

    @Override
    public void channelWritabilityChanged(ChannelHandlerContext ctx)
    {
        this.connection.updateReading();
        if(ctx.channel().isWritable())
        {
            // What was held back while the client caught up goes now
            this.connection.getAttachedSessions().forEach(session -> SessionRpc.of(session).resume());
        }

        ctx.fireChannelWritabilityChanged();
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object event) throws Exception
    {
        if(event instanceof WebSocketServerProtocolHandler.HandshakeComplete complete)
        {
            // Behind a trusted reverse proxy the upgrade request names the real client, as plain HTTP requests do
            this.connection.setRemoteAddress(HttpRequestHandler.clientAddress(
                    this.connection.getConnectionAddress(), complete.requestHeaders()));
        }

        if(event instanceof IdleStateEvent idle && idle.state() == IdleState.READER_IDLE)
        {
            if(this.pinged)
            {
                ctx.close();
                return;
            }

            this.pinged = true;
            this.connection.sendFrame(Frames.build(FrameType.PING, null));
            return;
        }

        super.userEventTriggered(ctx, event);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx)
    {
        this.connection.closed();
        ctx.fireChannelInactive();
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause)
    {
        log.debug("{} connection error: {}", this.transport.getName(), cause.getMessage());
        ctx.close();
    }
}
