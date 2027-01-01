package net.nosial.socialbox.server.classes.transport;

import net.nosial.socialbox.enums.TransportType;
import io.netty.buffer.Unpooled;
import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.DefaultEventLoopGroup;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.channel.local.LocalAddress;
import io.netty.channel.local.LocalChannel;
import io.netty.channel.local.LocalServerChannel;
import io.netty.handler.codec.http.DefaultFullHttpRequest;
import io.netty.handler.codec.http.DefaultHttpHeaders;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaders;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpVersion;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.protocol.HttpEnvelopes;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.HttpRoute;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import net.nosial.socialbox.server.classes.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class HttpRequestHandlerTest
{
    private static EventLoopGroup group;
    private static Channel server;
    private static LocalAddress address;

    @BeforeAll
    public static void configure() throws InterruptedException
    {
        Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
        group = new DefaultEventLoopGroup(1);
        address = new LocalAddress("http-request-handler-test-" + UUID.randomUUID());
        server = new ServerBootstrap().group(group).channel(LocalServerChannel.class).childHandler(new ChannelInitializer<LocalChannel>()
        {
            @Override
            protected void initChannel(LocalChannel channel)
            {
                channel.pipeline().addLast(new HttpRequestHandler(TransportType.HTTP, true, true));
            }
        }).bind(address).sync().channel();
    }

    @AfterAll
    public static void stop()
    {
        server.close().awaitUninterruptibly();
        group.shutdownGracefully(0, 1, TimeUnit.SECONDS).awaitUninterruptibly();
    }

    @Test
    public void testRoutes()
    {
        Client channel = connect();
        FullHttpResponse ping = exchange(channel, request(HttpMethod.GET, "/ping", null, new byte[0]));
        assertEquals(200, ping.status().code());
        assertEquals("OK", ping.content().toString(StandardCharsets.UTF_8));

        FullHttpResponse missing = exchange(channel, request(HttpMethod.GET, "/nothing", null, new byte[0]));
        assertEquals(404, missing.status().code());
        assertEquals(Integer.toString(StandardError.TRANSPORT_DISABLED.getCode()), missing.headers().get(HttpHeader.ERROR.getName()));
    }

    @Test
    public void testForwardedAddress(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, "transport:\n  trusted_proxies: [ \"10.0.0.0/8\" ]\n");
        Configuration.initialize(file);
        try
        {
            InetAddress proxy = InetAddress.ofLiteral("10.0.0.1");
            InetAddress stranger = InetAddress.ofLiteral("198.51.100.7");
            HttpHeaders headers = new DefaultHttpHeaders();
            assertEquals(proxy, HttpRequestHandler.clientAddress(proxy, headers));

            headers.add("X-Forwarded-For", "192.0.2.1");
            headers.add("X-Forwarded-For", "192.0.2.2, 203.0.113.9");
            assertEquals(InetAddress.ofLiteral("203.0.113.9"), HttpRequestHandler.clientAddress(proxy, headers));
            assertEquals(stranger, HttpRequestHandler.clientAddress(stranger, headers));
        }
        finally
        {
            Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
        }
    }

    @Test
    public void testConnectionErrorCloses()
    {
        EmbeddedChannel channel = new EmbeddedChannel(new HttpRequestHandler(TransportType.HTTP, true, true));
        channel.pipeline().fireExceptionCaught(new IOException("Connection reset"));
        assertFalse(channel.isOpen());
        // Throws what reached the end of the pipeline, which Netty would warn about
        channel.checkException();
    }

    @Test
    public void testDataErrorHidesInternalFailures()
    {
        FullHttpResponse response = HttpRequestHandler.dataError(SocialboxException.internal("Database query failed: secret_table", null));
        assertEquals(StandardError.INTERNAL_SERVER_ERROR.getDataPlaneStatus(), response.status().code());
        assertEquals(Integer.toString(StandardError.INTERNAL_SERVER_ERROR.getCode()), response.headers().get(HttpHeader.ERROR.getName()));
        assertFalse(response.content().toString(StandardCharsets.UTF_8).contains("secret_table"));

        FullHttpResponse refused = HttpRequestHandler.dataError(new SocialboxException(StandardError.CHUNK_INVALID, "Too short"));
        assertTrue(refused.content().toString(StandardCharsets.UTF_8).contains("Too short"));
    }

    @Test
    public void testMalformedEnvelopes()
    {
        Client channel = connect();
        FullHttpResponse noMode = exchange(channel, request(HttpMethod.POST, "/", Protocol.CONTENT_TYPE_SEALED, new byte[40]));
        assertEquals(400, noMode.status().code());
        assertEquals(Integer.toString(StandardError.RPC_BAD_REQUEST.getCode()), noMode.headers().get(HttpHeader.ERROR.getName()));

        FullHttpResponse wrongType = exchange(channel, rpc("application/octet-stream", new byte[40]));
        assertEquals(400, wrongType.status().code());
        assertEquals(Integer.toString(StandardError.RPC_BAD_REQUEST.getCode()), wrongType.headers().get(HttpHeader.ERROR.getName()));

        FullHttpResponse noHeaders = exchange(channel, rpc(Protocol.CONTENT_TYPE_SEALED, new byte[40]));
        assertEquals(400, noHeaders.status().code());

        FullHttpRequest partial = rpc(Protocol.CONTENT_TYPE_SEALED, new byte[40]);
        HttpEnvelopes.toHeaders(EnvelopeHeader.now(EnvelopeType.MESSAGES, UUID.randomUUID(), 1)).forEach(partial.headers()::set);
        partial.headers().set(HttpHeader.SEQUENCE.getName(), "not a number");
        assertEquals(400, exchange(channel, partial).status().code());
    }

    @Test
    public void testOrder()
    {
        Client channel = connect();
        channel.channel().writeAndFlush(request(HttpMethod.GET, "/ping", null, new byte[0]));
        channel.channel().writeAndFlush(request(HttpMethod.GET, "/nothing", null, new byte[0]));
        assertEquals(200, await(channel).status().code());
        assertEquals(404, await(channel).status().code());
    }

    @Test
    public void testErrorHeaders()
    {
        FullHttpResponse limited = HttpRequestHandler.error(new SocialboxException(StandardError.RATE_LIMITED, "Slow down", Map.of("retry_after", 7L)), 3);
        assertEquals(429, limited.status().code());
        assertEquals("7", limited.headers().get(HttpHeader.RETRY_AFTER.getName()));
        assertEquals(Integer.toString(StandardError.TOO_MANY_REQUESTS.getCode()), limited.headers().get(HttpHeader.ERROR.getName()));

        FullHttpResponse expired = HttpRequestHandler.error(new SocialboxException(StandardError.SESSION_EXPIRED, "Expired"), 0);
        assertEquals(401, expired.status().code());
    }

    private static FullHttpRequest rpc(String contentType, byte[] body)
    {
        FullHttpRequest request = request(HttpMethod.POST, HttpRoute.RPC.getPath(), contentType, body);
        request.headers().set(HttpHeader.MODE.getName(), HttpRoute.RPC.getMode());
        return request;
    }

    private static FullHttpRequest request(HttpMethod method, String path, String contentType, byte[] body)
    {
        FullHttpRequest request = new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, method, path, Unpooled.wrappedBuffer(body));
        if(contentType != null)
        {
            request.headers().set(HttpHeaderNames.CONTENT_TYPE, contentType);
        }

        return request;
    }

    private static Client connect()
    {
        BlockingQueue<FullHttpResponse> responses = new LinkedBlockingQueue<>();
        Channel channel = new Bootstrap().group(group).channel(LocalChannel.class).handler(new SimpleChannelInboundHandler<FullHttpResponse>(false)
        {
            @Override
            protected void channelRead0(ChannelHandlerContext ctx, FullHttpResponse response)
            {
                responses.add(response);
            }
        }).connect(address).syncUninterruptibly().channel();
        return new Client(channel, responses);
    }

    private static FullHttpResponse exchange(Client client, FullHttpRequest request)
    {
        client.channel().writeAndFlush(request);
        return await(client);
    }

    private static FullHttpResponse await(Client client)
    {
        try
        {
            FullHttpResponse response = client.responses().poll(10, TimeUnit.SECONDS);
            assertNotNull(response, "No response within 10 seconds");
            return response;
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for a response", e);
        }
    }

    private record Client(Channel channel, BlockingQueue<FullHttpResponse> responses)
    {
    }
}
