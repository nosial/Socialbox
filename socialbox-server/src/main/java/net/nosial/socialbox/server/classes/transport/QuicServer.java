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

import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.socket.nio.NioDatagramChannel;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpResponse;
import io.netty.handler.codec.http.LastHttpContent;
import io.netty.handler.codec.http3.Http3;
import io.netty.handler.codec.http3.Http3FrameToHttpObjectCodec;
import io.netty.handler.codec.http3.Http3ServerConnectionHandler;
import io.netty.handler.codec.quic.Quic;
import io.netty.handler.codec.quic.QuicChannel;
import io.netty.handler.codec.quic.QuicSslContext;
import io.netty.handler.codec.quic.BoringSSLContextOption;
import io.netty.handler.codec.quic.QuicSslContextBuilder;
import io.netty.handler.codec.quic.QuicStreamChannel;
import io.netty.handler.stream.ChunkedWriteHandler;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.configuration.TransportConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.concurrent.TimeUnit;

public final class QuicServer
{
    private static final Logger log = LoggerFactory.getLogger(QuicServer.class);

    /**
     * Binds the HTTP/3 listener, unless QUIC's native library is missing.
     *
     * @param group The event loops.
     * @param configuration The transport section, with TLS.
     * @param guard The connection limits shared with TCP.
     * @return The listener, null if QUIC is unavailable.
     * @throws InterruptedException If interrupted while binding.
     */
    public static Channel bind(EventLoopGroup group, TransportConfiguration configuration, ConnectionGuard guard) throws InterruptedException
    {
        if(!Quic.isAvailable())
        {
            log.warn("HTTP/3 is off, QUIC could not load: {}", String.valueOf(Quic.unavailabilityCause()));
            return null;
        }

        QuicSslContextBuilder builder = QuicSslContextBuilder.forServer(new File(configuration.tlsPrivateKey()), null, new File(configuration.tlsCertificate()))
                .applicationProtocols(Http3.supportedApplicationProtocols())
                .earlyData(false);
        QuicSslContext ssl;
        try
        {
            // Hybrid post-quantum key exchange first, as on the TCP port
            ssl = builder.option(BoringSSLContextOption.GROUPS, NettyServer.TLS_GROUPS).build();
        }
        catch(RuntimeException e)
        {
            log.warn("QUIC's BoringSSL refuses the hybrid post-quantum TLS groups, using its defaults: {}", e.getMessage());
            ssl = builder.option(BoringSSLContextOption.GROUPS, null).build();
        }
        int maxFrame = ProtocolConstant.MAX_FRAME_SIZE.getInt();
        int streams = configuration.maxInFlight();
        byte[] tokenKey = Cryptography.deriveKey(DomainLabel.QUIC_TOKEN, new LpWriter().str(ServerIdentity.getDomain()).toByteArray(),
                ServerIdentity.getInternalKey());

        ChannelHandler codec = Http3.newQuicServerCodecBuilder()
                .sslContext(ssl)
                .maxIdleTimeout(Math.max(configuration.idleTimeout(), Configuration.getUpdatesConfiguration().maxWait() + 30_000), TimeUnit.MILLISECONDS)
                .initialMaxStreamDataBidirectionalLocal(maxFrame)
                .initialMaxStreamDataBidirectionalRemote(maxFrame)
                .initialMaxData((long) maxFrame * 2)
                .initialMaxStreamsBidirectional(streams)
                .tokenHandler(new QuicTokens(tokenKey, System::currentTimeMillis))
                .handler(new ChannelInitializer<QuicChannel>()
                {
                    @Override
                    protected void initChannel(QuicChannel channel)
                    {
                        channel.pipeline().addLast("guard", guard);
                        channel.pipeline().addLast("h3", new Http3ServerConnectionHandler(new ChannelInitializer<QuicStreamChannel>()
                        {
                            @Override
                            protected void initChannel(QuicStreamChannel stream)
                            {
                                stream.pipeline().addLast("h3-codec", new Http3FrameToHttpObjectCodec(true));
                                stream.pipeline().addLast("h3-finish", new Finish());
                                stream.pipeline().addLast("chunked-writer", new ChunkedWriteHandler());
                                stream.pipeline().addLast("data", new DataRequestHandler());
                                stream.pipeline().addLast("http-aggregator", new HttpObjectAggregator(maxFrame, true));
                                stream.pipeline().addLast("http", new HttpRequestHandler(TransportType.HTTP3, true, false));
                            }
                        }));
                    }
                })
                .build();

        Channel channel = new Bootstrap().group(group).channel(NioDatagramChannel.class).handler(codec)
                .bind(configuration.bindAddress(), configuration.port()).sync().channel();
        log.info("Listening on {}:{} over UDP (h3)", configuration.bindAddress(), configuration.port());
        return channel;
    }

    /**
     * Ends each answer the HTTP/3 way. A request stream carries one exchange, so the server closes its side after the
     * last part, and HTTP/1.1's connection header, which HTTP/3 forbids, is dropped.
     */
    static final class Finish extends ChannelOutboundHandlerAdapter
    {
        @Override
        public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise)
        {
            if(message instanceof HttpResponse response)
            {
                response.headers().remove(HttpHeaderNames.CONNECTION);
            }

            if(message instanceof LastHttpContent)
            {
                ctx.write(message, promise.unvoid()).addListener(QuicStreamChannel.SHUTDOWN_OUTPUT);
                return;
            }

            ctx.write(message, promise);
        }
    }
}
