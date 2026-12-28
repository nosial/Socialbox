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
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.handler.flush.FlushConsolidationHandler;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.WriteBufferWaterMark;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.ssl.OpenSsl;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.OpenSslContextOption;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.ssl.SslProvider;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.server.classes.configuration.TransportConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public final class NettyServer
{
    private static final Logger log = LoggerFactory.getLogger(NettyServer.class);
    public static final String[] TLS_GROUPS = {"X25519MLKEM768", "X25519", "P-256"};

    private final TransportConfiguration configuration;
    private final List<Channel> channels;
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;

    /**
     * Creates the server.
     *
     * @param configuration The transport configuration.
     */
    public NettyServer(TransportConfiguration configuration)
    {
        this.configuration = configuration;
        this.channels = new ArrayList<>();
    }

    /**
     * Binds every listener.
     *
     * @throws InterruptedException If interrupted while binding.
     */
    public void start() throws InterruptedException
    {
        SslContext sslContext = null;
        if(this.configuration.isTlsEnabled())
        {
            try
            {
                SslProvider provider = OpenSsl.isAvailable() ? SslProvider.OPENSSL : SslProvider.JDK;
                SslContextBuilder builder = SslContextBuilder.forServer(new File(this.configuration.tlsCertificate()),
                        new File(this.configuration.tlsPrivateKey())).sslProvider(provider).protocols("TLSv1.3");
                if(provider == SslProvider.OPENSSL)
                {
                    try
                    {
                        sslContext = builder.option(OpenSslContextOption.GROUPS, TLS_GROUPS).build();
                    }
                    catch(Exception e)
                    {
                        log.warn("This BoringSSL refuses the hybrid post-quantum TLS groups, using its defaults: {}", e.getMessage());
                    }
                }

                if(sslContext == null)
                {
                    sslContext = builder.option(OpenSslContextOption.GROUPS, null).build();
                }
                log.info("TLS by {}", provider == SslProvider.OPENSSL ? OpenSsl.versionString() : "the JDK");
            }
            catch(Exception e)
            {
                throw new IllegalStateException("Failed to load the TLS certificate", e);
            }
        }

        this.bossGroup = new MultiThreadIoEventLoopGroup(1, NioIoHandler.newFactory());
        this.workerGroup = new MultiThreadIoEventLoopGroup(NioIoHandler.newFactory());
        Set<TransportType> transports = this.configuration.enabled();
        SslContext context = sslContext;
        ConnectionGuard guard = new ConnectionGuard(this.configuration.maxConnections(), this.configuration.maxConnectionsPerAddress(),
                this.configuration.maxConnectionsPerPeer());
        int maxFrame = ProtocolConstant.MAX_FRAME_SIZE.getInt();
        ServerBootstrap bootstrap = new ServerBootstrap()
                .group(this.bossGroup, this.workerGroup)
                .channel(NioServerSocketChannel.class)
                .childOption(ChannelOption.TCP_NODELAY, true)
                .childOption(ChannelOption.SO_KEEPALIVE, true)
                .childOption(ChannelOption.WRITE_BUFFER_WATER_MARK, new WriteBufferWaterMark(Math.min(maxFrame, 256 * 1024),
                        Math.min(maxFrame, 256 * 1024) * 4))
                .childHandler(new ChannelInitializer<SocketChannel>()
                {
                    @Override
                    protected void initChannel(SocketChannel channel)
                    {
                        channel.pipeline().addLast("flush", new FlushConsolidationHandler(FlushConsolidationHandler.DEFAULT_EXPLICIT_FLUSH_AFTER_FLUSHES, true));
                        channel.pipeline().addLast("guard", guard);
                        channel.pipeline().addLast("sniffer", new ProtocolSniffer(transports, context));
                    }
                });

        this.channels.add(bootstrap.bind(this.configuration.bindAddress(), this.configuration.port()).sync().channel());
        log.info("Listening on {}:{} ({}){}", this.configuration.bindAddress(), this.configuration.port(),
                String.join(", ", transports.stream().map(TransportType::getName).toList()), context == null ? "" : " with TLS");

        if(transports.contains(TransportType.HTTP3))
        {
            Channel quic = QuicServer.bind(this.workerGroup, this.configuration, guard);
            if(quic != null)
            {
                this.channels.add(quic);
            }
        }
    }

    /**
     * Blocks until every listener is closed.
     *
     * @throws InterruptedException If interrupted.
     */
    public void awaitTermination() throws InterruptedException
    {
        for(Channel channel : this.channels)
        {
            channel.closeFuture().sync();
        }
    }

    /**
     * Closes every listener.
     */
    public void stop()
    {
        this.channels.forEach(channel -> channel.close().awaitUninterruptibly(5_000));
        if(this.bossGroup != null)
        {
            this.bossGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).awaitUninterruptibly(10_000);
        }

        if(this.workerGroup != null)
        {
            this.workerGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).awaitUninterruptibly(10_000);
        }
    }
}
