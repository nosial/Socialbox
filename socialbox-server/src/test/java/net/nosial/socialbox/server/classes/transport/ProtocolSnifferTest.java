package net.nosial.socialbox.server.classes.transport;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.http.DefaultFullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpClientCodec;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FrameType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.protocol.TransportError;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class ProtocolSnifferTest
{
    @Test
    public void testDisabledTcp()
    {
        EmbeddedChannel channel = new EmbeddedChannel(new ProtocolSniffer(EnumSet.of(TransportType.HTTP), null));
        channel.writeInbound(Unpooled.wrappedBuffer(Protocol.TCP_PREAMBLE));
        ByteBuf reply = channel.readOutbound();
        assertNotNull(reply);
        int length = reply.readInt();
        byte[] frame = new byte[length];
        reply.readBytes(frame);
        reply.release();
        assertEquals(FrameType.ERROR.getCode(), frame[0] & 0xFF);
        TransportError error = Codec.decode(Encoding.MSGPACK, Arrays.copyOfRange(frame, 1, frame.length), TransportError.class);
        assertEquals(StandardError.TRANSPORT_DISABLED.getCode(), error.code());
        assertFalse(channel.isOpen());
    }

    @Test
    public void testDisabledHttp() throws Exception
    {
        TransportError error = this.request(EnumSet.of(TransportType.TCP), "GET /info HTTP/1.1\r\nHost: test\r\n\r\n");
        assertEquals(StandardError.TRANSPORT_DISABLED.getCode(), error.code());
    }

    @Test
    public void testDisabledWebSocket() throws Exception
    {
        TransportError error = this.request(EnumSet.of(TransportType.TCP, TransportType.HTTP), "GET /ws HTTP/1.1\r\nHost: test\r\n" +
                "Upgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n");
        assertEquals(StandardError.TRANSPORT_DISABLED.getCode(), error.code());
    }

    @Test
    public void testConnectionErrorCloses()
    {
        EmbeddedChannel channel = new EmbeddedChannel(new ProtocolSniffer(EnumSet.of(TransportType.HTTP), null));
        channel.pipeline().fireExceptionCaught(new IOException("Connection reset"));
        assertFalse(channel.isOpen());
        // Throws what reached the end of the pipeline, which Netty would warn about
        channel.checkException();
    }

    private TransportError request(Set<TransportType> transports, String request) throws InterruptedException
    {
        EmbeddedChannel server = new EmbeddedChannel(new ProtocolSniffer(transports, null));
        server.writeInbound(Unpooled.copiedBuffer(request, StandardCharsets.US_ASCII));
        ByteBuf raw = null;
        for(int attempt = 0; attempt < 200 && raw == null; attempt++)
        {
            Thread.sleep(10);
            server.runPendingTasks();
            raw = server.readOutbound();
        }

        assertNotNull(raw);
        EmbeddedChannel client = new EmbeddedChannel(new HttpClientCodec(), new HttpObjectAggregator(1 << 20));
        client.writeOutbound(new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, HttpMethod.GET, "/"));
        client.writeInbound(raw);
        FullHttpResponse response = client.readInbound();
        assertNotNull(response);
        assertEquals(HttpResponseStatus.NOT_FOUND, response.status());
        byte[] body = new byte[response.content().readableBytes()];
        response.content().readBytes(body);
        response.release();
        return Codec.decode(Encoding.JSON, body, TransportError.class);
    }
}
