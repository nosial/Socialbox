package net.nosial.socialbox.server.classes.transport;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.quic.Quic;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class QuicTokensTest
{
    private static final InetSocketAddress CLIENT = new InetSocketAddress("192.0.2.7", 50_000);

    @Test
    public void testTokens()
    {
        AtomicLong now = new AtomicLong(1_000_000);
        QuicTokens tokens = new QuicTokens(new byte[32], now::get);
        ByteBuf dcid = Unpooled.wrappedBuffer(new byte[]{1, 2, 3, 4, 5, 6, 7, 8});
        ByteBuf token = Unpooled.buffer();
        tokens.writeToken(token, dcid, CLIENT);

        assertEquals(24, tokens.validateToken(token, CLIENT));
        assertEquals(-1, tokens.validateToken(token, new InetSocketAddress("192.0.2.8", 50_000)));
        assertEquals(-1, tokens.validateToken(token, new InetSocketAddress("192.0.2.7", 50_001)));
        assertEquals(-1, new QuicTokens(new byte[]{1}, now::get).validateToken(token, CLIENT));

        ByteBuf flipped = token.copy();
        flipped.setByte(10, flipped.getByte(10) ^ 1);
        assertEquals(-1, tokens.validateToken(flipped, CLIENT));
        ByteBuf otherId = token.copy();
        otherId.setByte(otherId.writerIndex() - 1, 9);
        assertEquals(-1, tokens.validateToken(otherId, CLIENT));
        assertEquals(-1, tokens.validateToken(Unpooled.wrappedBuffer(new byte[10]), CLIENT));

        now.addAndGet(QuicTokens.LIFETIME);
        assertEquals(24, tokens.validateToken(token, CLIENT));
        now.incrementAndGet();
        assertEquals(-1, tokens.validateToken(token, CLIENT));
        now.set(999_999);
        assertEquals(-1, tokens.validateToken(token, CLIENT), "a token from the future");
    }

    @Test
    public void testConnectionIdLengths()
    {
        AtomicLong now = new AtomicLong(1_000_000);
        QuicTokens tokens = new QuicTokens(new byte[32], now::get);
        ByteBuf empty = Unpooled.buffer();
        tokens.writeToken(empty, Unpooled.EMPTY_BUFFER, CLIENT);
        assertEquals(24, tokens.validateToken(empty, CLIENT));

        ByteBuf longest = Unpooled.buffer();
        tokens.writeToken(longest, Unpooled.wrappedBuffer(new byte[Quic.MAX_CONN_ID_LEN]), CLIENT);
        assertEquals(tokens.maxTokenLength(), longest.readableBytes());
        assertEquals(24, tokens.validateToken(longest, CLIENT));

        ByteBuf tooLong = longest.copy().writeByte(0);
        assertEquals(-1, tokens.validateToken(tooLong, CLIENT));
        assertEquals(-1, tokens.validateToken(Unpooled.EMPTY_BUFFER, CLIENT));
        assertEquals(-1, tokens.validateToken(empty.copy(0, 23), CLIENT));
    }

    @Test
    public void testForgedTimes()
    {
        AtomicLong now = new AtomicLong(1_000_000);
        QuicTokens tokens = new QuicTokens(new byte[32], now::get);
        for(long time : new long[]{Long.MIN_VALUE, Long.MAX_VALUE, -1, 0})
        {
            ByteBuf token = Unpooled.buffer();
            token.writeLong(time).writeBytes(new byte[16]).writeBytes(new byte[8]);
            assertEquals(-1, tokens.validateToken(token, CLIENT), String.valueOf(time));
        }

        now.set(Long.MAX_VALUE);
        ByteBuf old = Unpooled.buffer();
        new QuicTokens(new byte[32], () -> Long.MIN_VALUE).writeToken(old, Unpooled.wrappedBuffer(new byte[8]), CLIENT);
        assertEquals(-1, tokens.validateToken(old, CLIENT));
    }

}
