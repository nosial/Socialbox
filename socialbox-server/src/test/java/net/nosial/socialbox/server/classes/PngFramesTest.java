package net.nosial.socialbox.server.classes;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class PngFramesTest
{
    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    private static final class Png
    {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Png()
        {
            this.out.writeBytes(SIGNATURE);
        }

        Png chunk(String type, byte[] data)
        {
            this.out.writeBytes(ByteBuffer.allocate(4).putInt(data.length).array());
            this.out.writeBytes(type.getBytes(StandardCharsets.US_ASCII));
            this.out.writeBytes(data);
            this.out.writeBytes(new byte[4]);
            return this;
        }

        Png ihdr(int width, int height)
        {
            return this.chunk("IHDR", ByteBuffer.allocate(13).putInt(width).putInt(height).put((byte) 8).put((byte) 6).array());
        }

        Png actl(int frames)
        {
            return this.chunk("acTL", ByteBuffer.allocate(8).putInt(frames).putInt(0).array());
        }

        Png fctl(int sequence, int width, int height, int x, int y, int delayNumerator, int delayDenominator)
        {
            return this.chunk("fcTL", ByteBuffer.allocate(26).putInt(sequence).putInt(width).putInt(height).putInt(x).putInt(y)
                    .putShort((short) delayNumerator).putShort((short) delayDenominator).put((byte) 0).put((byte) 0).array());
        }

        Png data(String type)
        {
            return this.chunk(type, new byte[37]);
        }

        Png iend()
        {
            return this.chunk("IEND", new byte[0]);
        }

        byte[] bytes()
        {
            return this.out.toByteArray();
        }
    }

    private static PngFrames.Info scan(byte[] png, long width, long height) throws IOException
    {
        return PngFrames.scan(new ByteArrayInputStream(png), width, height);
    }

    @Test
    public void readsStills() throws IOException
    {
        byte[] still = new Png().ihdr(64, 64).chunk("sRGB", new byte[1]).data("IDAT").data("IDAT").iend().bytes();
        assertEquals(new PngFrames.Info(1, 0), scan(still, 64, 64));
        assertNull(scan(still, 64, 128));
        assertNull(scan(still, 128, 64));
    }

    @Test
    public void readsAnimations() throws IOException
    {
        byte[] animation = new Png().ihdr(128, 128).actl(3).fctl(0, 128, 128, 0, 0, 10, 100).data("IDAT").fctl(1, 128, 128, 0, 0, 1, 4)
                .data("fdAT").fctl(3, 128, 128, 0, 0, 5, 0).data("fdAT").iend().bytes();
        assertEquals(new PngFrames.Info(3, 100 + 250 + 50), scan(animation, 128, 128));
    }

    @Test
    public void refusesMalformedOutput() throws IOException
    {
        assertNull(scan("not a png".getBytes(StandardCharsets.US_ASCII), 64, 64));
        assertNull(scan(new Png().chunk("sRGB", new byte[1]).ihdr(64, 64).data("IDAT").iend().bytes(), 64, 64));
        assertNull(scan(new Png().ihdr(64, 64).iend().bytes(), 64, 64));
        assertNull(scan(new Png().ihdr(64, 64).data("IDAT").bytes(), 64, 64));
        byte[] animation = new Png().ihdr(64, 64).actl(2).fctl(0, 64, 64, 0, 0, 1, 10).data("IDAT").fctl(1, 64, 64, 0, 0, 1, 10).data("fdAT")
                .iend().bytes();
        assertEquals(new PngFrames.Info(2, 200), scan(animation, 64, 64));
        for(int length = 0; length < animation.length; length++)
        {
            assertNull(scan(Arrays.copyOf(animation, length), 64, 64), "truncated to " + length);
        }
    }

    @Test
    public void refusesInconsistentAnimations() throws IOException
    {
        assertNull(scan(new Png().ihdr(64, 64).actl(3).fctl(0, 64, 64, 0, 0, 1, 10).data("IDAT").iend().bytes(), 64, 64));
        assertNull(scan(new Png().ihdr(64, 64).actl(1).fctl(0, 64, 64, 0, 0, 1, 10).data("IDAT").fctl(1, 64, 64, 0, 0, 1, 10).data("fdAT")
                .iend().bytes(), 64, 64));
        assertNull(scan(new Png().ihdr(64, 64).actl(0).data("IDAT").iend().bytes(), 64, 64));
        assertNull(scan(new Png().ihdr(64, 64).actl(1).actl(1).fctl(0, 64, 64, 0, 0, 1, 10).data("IDAT").iend().bytes(), 64, 64));
        assertNull(scan(new Png().ihdr(64, 64).data("IDAT").actl(1).fctl(0, 64, 64, 0, 0, 1, 10).iend().bytes(), 64, 64));
        assertNull(scan(new Png().ihdr(64, 64).fctl(0, 64, 64, 0, 0, 1, 10).data("IDAT").iend().bytes(), 64, 64));
        assertNull(scan(new Png().ihdr(64, 64).actl(1).fctl(0, 32, 64, 0, 0, 1, 10).data("IDAT").iend().bytes(), 64, 64));
        assertNull(scan(new Png().ihdr(64, 64).actl(1).fctl(0, 64, 64, 1, 0, 1, 10).data("IDAT").iend().bytes(), 64, 64));
        assertNull(scan(new Png().ihdr(64, 64).chunk("acTL", new byte[9]).data("IDAT").iend().bytes(), 64, 64));
        assertNull(scan(new Png().ihdr(64, 64).actl(1).chunk("fcTL", new byte[25]).data("IDAT").iend().bytes(), 64, 64));
    }
}
