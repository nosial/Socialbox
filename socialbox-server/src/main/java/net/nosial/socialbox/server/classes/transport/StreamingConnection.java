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

import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.handler.codec.http.websocketx.BinaryWebSocketFrame;
import net.nosial.socialbox.enums.FrameType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.server.SocialboxServer;
import net.nosial.socialbox.server.classes.rpc.SessionRpc;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.interfaces.ConnectionInterface;
import net.nosial.socialbox.server.objects.SessionRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class StreamingConnection implements ConnectionInterface
{
    private static final Logger log = LoggerFactory.getLogger(StreamingConnection.class);

    private final Channel channel;
    private final TransportType transport;
    private final int maxInFlight;
    private final long writeStallTimeout;
    private final long maxInFlightBytes;
    private final AtomicInteger inFlight;
    private final AtomicLong bytesInFlight;
    private final Set<SessionRow> sessions;
    private volatile long stalledSince;
    private volatile InetAddress forwarded;

    /**
     * Creates a connection.
     *
     * @param channel The Netty channel.
     * @param transport The transport (TCP or WEBSOCKET).
     * @param maxInFlight The most frames processed at once.
     * @param writeStallTimeout Milliseconds the client may stop reading before the connection is closed.
     */
    public StreamingConnection(Channel channel, TransportType transport, int maxInFlight, long writeStallTimeout)
    {
        this.channel = channel;
        this.transport = transport;
        this.maxInFlight = maxInFlight;
        this.writeStallTimeout = writeStallTimeout;
        this.maxInFlightBytes = ProtocolConstant.MAX_FRAME_SIZE.getValue();
        this.inFlight = new AtomicInteger();
        this.bytesInFlight = new AtomicLong();
        this.sessions = ConcurrentHashMap.newKeySet();
    }

    @Override
    public TransportType getTransport()
    {
        return this.transport;
    }

    @Override
    public void sendEnvelope(SealedEnvelope envelope)
    {
        if(EnvelopeHeader.SIZE + (long) envelope.payload().length > ProtocolConstant.MAX_FRAME_SIZE.getValue())
        {
            throw new IllegalArgumentException("The frame payload is too large");
        }

        // The frame type, header and payload go out as they are, not copied into one frame array twice
        this.sendFrame(Unpooled.wrappedBuffer(new byte[]{(byte) FrameType.ENVELOPE.getCode()}, envelope.header().encode(), envelope.payload()));
    }

    /**
     * Returns the client's network address.
     *
     * @return The address, null if unknown.
     */
    public InetAddress getRemoteAddress()
    {
        InetAddress forwarded = this.forwarded;
        return forwarded != null ? forwarded : this.getConnectionAddress();
    }

    /**
     * Returns the address the connection itself comes from (a reverse proxy's, if there is one).
     *
     * @return The address, null if unknown.
     */
    public InetAddress getConnectionAddress()
    {
        return this.channel.remoteAddress() instanceof InetSocketAddress socket ? socket.getAddress() : null;
    }

    /**
     * Sets the client's address as a trusted reverse proxy named it.
     *
     * @param address The address, may be null.
     */
    public void setRemoteAddress(InetAddress address)
    {
        this.forwarded = address;
    }

    @Override
    public boolean isOpen()
    {
        return this.channel.isActive();
    }

    @Override
    public boolean attach(SessionRow session)
    {
        if(this.sessions.contains(session))
        {
            return false;
        }

        // Attached before it is added, so every removal from the set (here or in closed()) pairs with an attach
        SessionManager.attach(session);
        if(!this.sessions.add(session))
        {
            SessionManager.detach(session);
            return false;
        }

        if(!this.channel.isActive() && this.sessions.remove(session))
        {
            // The connection closed while attaching; closed() may already have run
            SessionManager.detach(session);
        }

        return true;
    }

    @Override
    public Set<SessionRow> getAttachedSessions()
    {
        return Set.copyOf(this.sessions);
    }

    /**
     * Processes a received frame on a virtual thread, pausing reads while the connection has too many frames in
     * flight.
     *
     * @param frame The frame bytes ({@code type || payload}).
     */
    public void receive(byte[] frame)
    {
        this.inFlight.incrementAndGet();
        this.bytesInFlight.addAndGet(frame.length);
        if(!this.canRead())
        {
            this.updateReading();
        }

        SocialboxServer.EXECUTOR.execute(() ->
        {
            try
            {
                FrameProcessor.handle(frame, this);
            }
            catch(Throwable e)
            {
                log.error("Failed to process a frame", e);
                this.close();
            }
            finally
            {
                this.bytesInFlight.addAndGet(-frame.length);
                this.inFlight.decrementAndGet();
                if(!this.channel.config().isAutoRead())
                {
                    this.updateReading();
                }
            }
        });
    }

    /**
     * Sends a frame. Frames to a client that stopped reading for longer than the write stall timeout close the
     * connection instead of queueing more data.
     *
     * @param frame The frame bytes.
     */
    public void sendFrame(byte[] frame)
    {
        this.sendFrame(Unpooled.wrappedBuffer(frame));
    }

    /**
     * Sends a frame held in a buffer, which this takes over.
     *
     * @param frame The frame.
     */
    public void sendFrame(ByteBuf frame)
    {
        if(!this.channel.isActive())
        {
            frame.release();
            return;
        }

        if(!this.channel.isWritable())
        {
            long now = System.currentTimeMillis();
            if(this.stalledSince == 0)
            {
                this.stalledSince = now;
            }
            else if(now - this.stalledSince > this.writeStallTimeout)
            {
                log.debug("Closing a connection whose client stopped reading");
                frame.release();
                this.close();
                return;
            }
        }
        else
        {
            this.stalledSince = 0;
        }

        if(this.transport == TransportType.WEBSOCKET)
        {
            this.channel.writeAndFlush(new BinaryWebSocketFrame(frame));
        }
        else
        {
            this.channel.writeAndFlush(frame);
        }
    }

    /**
     * Resumes or pauses reading after the writability of the channel or the number of frames in flight changed.
     */
    public void updateReading()
    {
        // Decided on the event loop only, because two threads deciding at once could leave reading paused for good
        if(!this.channel.eventLoop().inEventLoop())
        {
            this.channel.eventLoop().execute(this::updateReading);
            return;
        }

        boolean writable = this.channel.isWritable();
        if(writable)
        {
            this.stalledSince = 0;
        }

        this.channel.config().setAutoRead(writable && this.canRead());
    }

    /**
     * Returns whether the connection may read more frames. Until a session is attached only one frame runs at a time,
     * so an unauthenticated client cannot make the server hold many frames before any of them is checked.
     *
     * @return Whether the frames in flight leave room for another.
     */
    private boolean canRead()
    {
        int limit = this.sessions.isEmpty() ? 1 : this.maxInFlight;
        return this.inFlight.get() < limit && this.bytesInFlight.get() < this.maxInFlightBytes;
    }

    @Override
    public boolean canSend()
    {
        return this.channel.isActive() && this.channel.isWritable();
    }

    /**
     * Releases the sessions the connection held once it closed. Their subscriptions stay with the sessions, which may
     * go on over another connection.
     */
    public void closed()
    {
        for(SessionRow session : this.sessions)
        {
            if(this.sessions.remove(session))
            {
                SessionRpc.detach(this, session);
                SessionManager.detach(session);
            }
        }
    }

    /**
     * Closes the connection.
     */
    public void close()
    {
        this.channel.close();
    }
}
