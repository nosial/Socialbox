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

import net.nosial.socialbox.enums.ProtocolConstant;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.codec.ByteToMessageDecoder;
import io.netty.handler.codec.LengthFieldBasedFrameDecoder;
import io.netty.handler.codec.LengthFieldPrepender;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpDecoderConfig;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.stream.ChunkedWriteHandler;
import io.netty.handler.codec.http.websocketx.WebSocketFrameAggregator;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolConfig;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.timeout.IdleStateHandler;
import io.netty.util.concurrent.ScheduledFuture;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.protocol.Frames;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FrameType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.protocol.TransportError;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.configuration.TransportConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public final class ProtocolSniffer extends ByteToMessageDecoder
{
    private static final Logger log = LoggerFactory.getLogger(ProtocolSniffer.class);
    private static final String[] HTTP_METHODS = {"GET ", "POST", "PUT ", "HEAD", "OPTI", "DELE", "PATC"};
    private static final int MAX_HEADER_SIZE = 16_384;

    private final Set<TransportType> transports;
    private final SslContext sslContext;
    private ScheduledFuture<?> timeout;

    /**
     * Creates a sniffer.
     *
     * @param transports The transports enabled on this port.
     * @param sslContext The TLS context, null if TLS is not configured or already terminated.
     */
    public ProtocolSniffer(Set<TransportType> transports, SslContext sslContext)
    {
        this.transports = transports;
        this.sslContext = sslContext;
    }

    @Override
    public void handlerAdded(ChannelHandlerContext ctx)
    {
        long wait = Configuration.getTransportConfiguration().sniffTimeout();
        this.timeout = ctx.executor().schedule((Runnable) ctx::close, wait, TimeUnit.MILLISECONDS);
    }

    @Override
    protected void handlerRemoved0(ChannelHandlerContext ctx)
    {
        if(this.timeout != null)
        {
            this.timeout.cancel(false);
        }
    }

    @Override
    protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out)
    {
        if(in.readableBytes() < Protocol.TCP_PREAMBLE.length)
        {
            return;
        }

        ChannelPipeline pipeline = ctx.pipeline();
        String name = ctx.name();
        TransportConfiguration configuration = Configuration.getTransportConfiguration();
        int first = in.getUnsignedByte(in.readerIndex());
        if(first == 0x16)
        {
            if(this.sslContext == null)
            {
                in.skipBytes(in.readableBytes());
                ctx.close();
                return;
            }

            pipeline.addAfter(name, "tls", this.sslContext.newHandler(ctx.alloc()));
            pipeline.addAfter("tls", "sniffer-tls", new ProtocolSniffer(this.transports, null));
            pipeline.remove(this);
            return;
        }

        String preamble = in.toString(in.readerIndex(), Protocol.TCP_PREAMBLE.length, StandardCharsets.US_ASCII);
        if(preamble.equals(new String(Protocol.TCP_PREAMBLE, StandardCharsets.US_ASCII)))
        {
            if(!this.transports.contains(TransportType.TCP))
            {
                // Answer in the TCP framing the client speaks, so it learns to use another transport
                in.skipBytes(in.readableBytes());
                TransportError error = new TransportError(StandardError.TRANSPORT_DISABLED.getCode(), "This server does not offer the TCP transport", 0, null);
                byte[] frame = Frames.build(FrameType.ERROR, Codec.encode(Encoding.MSGPACK, error));
                ctx.writeAndFlush(ctx.alloc().buffer(4 + frame.length).writeInt(frame.length).writeBytes(frame)).addListener(ChannelFutureListener.CLOSE);
                return;
            }

            in.skipBytes(Protocol.TCP_PREAMBLE.length);
            pipeline.addAfter(name, "idle", new IdleStateHandler(configuration.idleTimeout(), 0, 0, TimeUnit.MILLISECONDS));
            pipeline.addAfter("idle", "frame-decoder", new LengthFieldBasedFrameDecoder(maxFrameSize() + 1, 0, 4, 0, 4));
            pipeline.addAfter("frame-decoder", "frame-encoder", new LengthFieldPrepender(4));
            pipeline.addAfter("frame-encoder", "tcp", new TcpFrameHandler());
            pipeline.remove(this);
            return;
        }

        if(in.readableBytes() < 4)
        {
            return;
        }

        if(isHttp(in.toString(in.readerIndex(), 4, StandardCharsets.US_ASCII)))
        {
            // Streaming (WebSocket) connections are pinged after the idle timeout; HTTP connections close sooner
            pipeline.addAfter(name, "idle", new IdleStateHandler(configuration.idleTimeout(), 0, 0, TimeUnit.MILLISECONDS));
            pipeline.addAfter("idle", "http-codec", new HttpServerCodec(new HttpDecoderConfig().setMaxHeaderSize(MAX_HEADER_SIZE)));
            pipeline.addAfter("http-codec", "chunked-writer", new ChunkedWriteHandler());
            pipeline.addAfter("chunked-writer", "data", new DataRequestHandler());
            pipeline.addAfter("data", "http-aggregator", new HttpObjectAggregator(maxFrameSize(), true));
            String last = "http-aggregator";
            if(this.transports.contains(TransportType.WEBSOCKET))
            {
                WebSocketServerProtocolConfig config = WebSocketServerProtocolConfig.newBuilder()
                        .websocketPath(Protocol.WEBSOCKET_PATH)
                        .subprotocols(Protocol.WEBSOCKET_SUBPROTOCOL)
                        .maxFramePayloadLength(maxFrameSize() + 1)
                        .checkStartsWith(false)
                        .build();
                pipeline.addAfter(last, "ws-protocol", new WebSocketServerProtocolHandler(config));
                pipeline.addAfter("ws-protocol", "ws-aggregator", new WebSocketFrameAggregator(maxFrameSize() + 1));
                pipeline.addAfter("ws-aggregator", "ws", new WebSocketFrameHandler());
                last = "ws";
            }

            pipeline.addAfter(last, "http", new HttpRequestHandler(TransportType.HTTP, this.transports.contains(TransportType.HTTP),
                    this.transports.contains(TransportType.WEBSOCKET)));
            pipeline.remove(this);
            return;
        }

        in.skipBytes(in.readableBytes());
        ctx.close();
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause)
    {
        log.debug("Connection error: {}", cause.getMessage());
        ctx.close();
    }

    /**
     * Returns whether the first bytes start an HTTP request line.
     *
     * @param prefix The first four bytes.
     * @return True for HTTP.
     */
    private static boolean isHttp(String prefix)
    {
        for(String method : HTTP_METHODS)
        {
            if(prefix.startsWith(method.trim()) || prefix.equals(method))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns {@code max_frame_size}.
     *
     * @return The size in bytes.
     */
    private static int maxFrameSize()
    {
        return ProtocolConstant.MAX_FRAME_SIZE.getInt();
    }
}
