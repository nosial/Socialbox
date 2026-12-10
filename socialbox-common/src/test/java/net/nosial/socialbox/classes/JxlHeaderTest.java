package net.nosial.socialbox.classes;

import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.objects.files.FileReference;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class JxlHeaderTest
{
    /**
     * Writes bits least significant first, as JPEG XL reads them.
     */
    static final class Bits
    {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private int current;
        private int count;

        Bits()
        {
            this.out.write(0xFF);
            this.out.write(0x0A);
        }

        Bits put(long value, int bits)
        {
            for(int i = 0; i < bits; i++)
            {
                this.current |= (int) ((value >>> i) & 1) << this.count;
                if(++this.count == 8)
                {
                    this.out.write(this.current);
                    this.current = 0;
                    this.count = 0;
                }
            }

            return this;
        }

        Bits size(long width, long height)
        {
            if(width == height && height % 8 == 0 && height <= 256)
            {
                return this.put(1, 1).put(height / 8 - 1, 5).put(1, 3);
            }

            this.put(0, 1).dimension(height).put(0, 3);
            return this.dimension(width);
        }

        Bits dimension(long value)
        {
            long v = value - 1;
            if(v < (1 << 9))
            {
                return this.put(0, 2).put(v, 9);
            }

            if(v < (1 << 13))
            {
                return this.put(1, 2).put(v, 13);
            }

            return v < (1 << 18) ? this.put(2, 2).put(v, 18) : this.put(3, 2).put(v, 30);
        }

        byte[] bytes()
        {
            ByteArrayOutputStream copy = new ByteArrayOutputStream();
            copy.writeBytes(this.out.toByteArray());
            copy.write(this.current);
            // Some image data after the header
            copy.writeBytes(new byte[32]);
            return copy.toByteArray();
        }
    }

    /**
     * Creates a byte array containing a minimal JPEG XL bare codestream with the specified image dimensions.
     *
     * @param width the image width to encode in the codestream header
     * @param height the image height to encode in the codestream header
     * @return the encoded image bytes containing the JPEG XL signature, size header, and placeholder image data
     */
    static byte[] image(long width, long height)
    {
        return new Bits().size(width, height).put(1, 1).bytes();
    }

    @Test
    public void readsSmallAndLargeSizes()
    {
        JxlHeader.Info small = JxlHeader.parse(image(128, 128));
        assertNotNull(small);
        assertEquals(128, small.width());
        assertEquals(128, small.height());
        assertFalse(small.animated());
        assertFalse(small.preview());

        JxlHeader.Info large = JxlHeader.parse(image(1000, 1000));
        assertNotNull(large);
        assertEquals(1000, large.width());
        assertEquals(1000, large.height());

        JxlHeader.Info wide = JxlHeader.parse(image(4000, 300));
        assertNotNull(wide);
        assertEquals(4000, wide.width());
        assertEquals(300, wide.height());

        JxlHeader.Info huge = JxlHeader.parse(image(300_000, 300_000));
        assertNotNull(huge);
        assertEquals(300_000, huge.width());
    }

    @Test
    public void readsEveryRatio()
    {
        long[][] ratios = {{1, 1}, {12, 10}, {4, 3}, {3, 2}, {16, 9}, {5, 4}, {2, 1}};
        for(int ratio = 1; ratio <= 7; ratio++)
        {
            byte[] data = new Bits().put(0, 1).dimension(90).put(ratio, 3).put(1, 1).bytes();
            JxlHeader.Info info = JxlHeader.parse(data);
            assertNotNull(info);
            assertEquals(90, info.height());
            assertEquals(90 * ratios[ratio - 1][0] / ratios[ratio - 1][1], info.width());
        }
    }

    @Test
    public void readsAnimationAndPreviewFlags()
    {
        // all_default 0, extra_fields 1, orientation 0, no intrinsic size, no preview, animation
        byte[] animated = new Bits().size(128, 128).put(0, 1).put(1, 1).put(0, 3).put(0, 1).put(0, 1).put(1, 1).bytes();
        assertTrue(JxlHeader.parse(animated).animated());

        byte[] preview = new Bits().size(128, 128).put(0, 1).put(1, 1).put(0, 3).put(0, 1).put(1, 1).bytes();
        assertTrue(JxlHeader.parse(preview).preview());

        // With an intrinsic size before the flags
        byte[] intrinsic = new Bits().size(128, 128).put(0, 1).put(1, 1).put(5, 3).put(1, 1).size(64, 64).put(0, 1).put(0, 1).bytes();
        JxlHeader.Info info = JxlHeader.parse(intrinsic);
        assertNotNull(info);
        assertFalse(info.animated());
        assertFalse(info.preview());
        assertEquals(128, info.width());

        // No extra fields, so nothing more follows
        byte[] plain = new Bits().size(128, 128).put(0, 1).put(0, 1).bytes();
        assertFalse(JxlHeader.parse(plain).animated());
    }

    @Test
    public void refusesWhatIsNotABareCodestream()
    {
        assertNull(JxlHeader.parse(null));
        assertNull(JxlHeader.parse(new byte[0]));
        assertNull(JxlHeader.parse(new byte[]{(byte) 0xFF, 0x0A}));
        assertNull(JxlHeader.parse("<svg></svg>".getBytes()));
        // The ISOBMFF container starts 00 00 00 0C 'JXL ' 0D 0A 87 0A
        assertNull(JxlHeader.parse(new byte[]{0, 0, 0, 0x0C, 'J', 'X', 'L', ' ', 0x0D, 0x0A, (byte) 0x87, 0x0A, 0, 0, 0, 0}));
        // PNG and JPEG
        assertNull(JxlHeader.parse(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}));
        assertNull(JxlHeader.parse(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}));
        // Truncated inside the size header
        assertNull(JxlHeader.parse(new byte[]{(byte) 0xFF, 0x0A, 0x02}));
    }

    @Test
    public void readsRealCodestreams() throws Exception
    {
        assertNull(Pictures.checkImage(fixture("valid-64.jxl"), 1024));
        assertNull(Pictures.checkImage(fixture("valid-1024.jxl"), 1024));
        assertNull(Pictures.checkImage(fixture("valid-alpha-128.jxl"), 1024));
        assertEquals(PictureProblem.DIMENSIONS, Pictures.checkImage(fixture("valid-1024.jxl"), 512));
        assertEquals(PictureProblem.INCORRECT_SIZE, Pictures.checkImage(fixture("not-square.jxl"), 1024));
        assertEquals(PictureProblem.DIMENSIONS, Pictures.checkImage(fixture("too-small.jxl"), 1024));
        // An animation's header passes; its frames, duration and pixels are checked as it decodes
        assertNull(Pictures.checkImage(fixture("animated.jxl"), 1024));
        assertNull(Pictures.checkImage(fixture("animated-too-many-frames.jxl"), 1024));
        assertNull(Pictures.checkImage(fixture("animated-too-long.jxl"), 1024));
        assertNull(Pictures.checkImage(fixture("animated-too-many-pixels.jxl"), 1024));
        assertTrue(JxlHeader.parse(fixture("animated.jxl")).animated());
        assertEquals(PictureProblem.FORMAT, Pictures.checkImage(fixture("container.jxl"), 1024));
        // The header of a damaged body still reads, and only a decode finds these
        assertNull(Pictures.checkImage(fixture("truncated.jxl"), 1024));
        assertNull(Pictures.checkImage(fixture("garbled.jxl"), 1024));
    }

    private static byte[] fixture(String name) throws Exception
    {
        try(var stream = JxlHeaderTest.class.getResourceAsStream("/pictures/" + name))
        {
            return stream.readAllBytes();
        }
    }

    @Test
    public void checksPictureImages()
    {
        assertNull(Pictures.checkImage(image(64, 64), 1024));
        assertNull(Pictures.checkImage(image(1024, 1024), 1024));
        assertEquals(PictureProblem.DIMENSIONS, Pictures.checkImage(image(56, 56), 1024));
        assertEquals(PictureProblem.DIMENSIONS, Pictures.checkImage(image(2048, 2048), 1024));
        assertEquals(PictureProblem.INCORRECT_SIZE, Pictures.checkImage(image(512, 256), 1024));
        assertEquals(PictureProblem.FORMAT, Pictures.checkImage("not an image".getBytes(), 1024));
        byte[] animated = new Bits().size(128, 128).put(0, 1).put(1, 1).put(0, 3).put(0, 1).put(0, 1).put(1, 1).bytes();
        assertNull(Pictures.checkImage(animated, 1024));
        byte[] preview = new Bits().size(128, 128).put(0, 1).put(1, 1).put(0, 3).put(0, 1).put(1, 1).bytes();
        assertEquals(PictureProblem.PREVIEW, Pictures.checkImage(preview, 1024));
    }

    @Test
    public void checksAnimations()
    {
        long frames = 120;
        long duration = 10_000;
        long pixels = 16L * 1024 * 1024;
        // A still, and animations at each limit
        assertNull(Pictures.checkAnimation(1, 0, 2048, 2048, frames, duration, 2048L * 2048));
        assertNull(Pictures.checkAnimation(120, 10_000, 256, 256, frames, duration, pixels));
        assertNull(Pictures.checkAnimation(16, 1_000, 1024, 1024, frames, duration, pixels));
        // Past each limit
        assertEquals(PictureProblem.FRAMES, Pictures.checkAnimation(121, 1_000, 64, 64, frames, duration, pixels));
        assertEquals(PictureProblem.DURATION, Pictures.checkAnimation(3, 10_001, 64, 64, frames, duration, pixels));
        assertEquals(PictureProblem.PIXELS, Pictures.checkAnimation(17, 1_000, 1024, 1024, frames, duration, pixels));
        // Huge values do not overflow into acceptance
        assertEquals(PictureProblem.PIXELS, Pictures.checkAnimation(8, 0, 1L << 30, 1L << 30, Long.MAX_VALUE, duration, Long.MAX_VALUE));
        assertEquals(PictureProblem.FRAMES, Pictures.checkAnimation(Long.MAX_VALUE, 0, 1L << 30, 1L << 30, frames, duration, pixels));
        // Nonsense from a decoder
        assertEquals(PictureProblem.UNDECODABLE, Pictures.checkAnimation(0, 0, 64, 64, frames, duration, pixels));
        assertEquals(PictureProblem.UNDECODABLE, Pictures.checkAnimation(1, -1, 64, 64, frames, duration, pixels));
    }

    @Test
    public void checksPictureReferences()
    {
        int chunk = 4 * 1024 * 1024;
        FileReference good = new FileReference("alice@coffee.com", UUID.randomUUID(), new byte[32], "picture.jxl", Protocol.PICTURE_CONTENT_TYPE, 5000, chunk);
        assertNull(Pictures.checkReference(good, "coffee.com", 256 * 1024));
        assertNull(Pictures.checkReference(good, "COFFEE.com", 256 * 1024));
        assertEquals(PictureProblem.HOST, Pictures.checkReference(good, "teapot.com", 256 * 1024));
        assertEquals(PictureProblem.REFERENCE, Pictures.checkReference(null, "coffee.com", 256 * 1024));
        assertEquals(PictureProblem.REFERENCE, Pictures.checkReference(new FileReference("alice@coffee.com", UUID.randomUUID(), new byte[3], "p",
                Protocol.PICTURE_CONTENT_TYPE, 5000, chunk), "coffee.com", 256 * 1024));
        assertEquals(PictureProblem.CONTENT_TYPE, Pictures.checkReference(new FileReference("alice@coffee.com", UUID.randomUUID(), new byte[32], "p",
                "image/png", 5000, chunk), "coffee.com", 256 * 1024));
        assertEquals(PictureProblem.SIZE, Pictures.checkReference(new FileReference("alice@coffee.com", UUID.randomUUID(), new byte[32], "p",
                Protocol.PICTURE_CONTENT_TYPE, 300 * 1024, chunk), "coffee.com", 256 * 1024));
        assertEquals(PictureProblem.SIZE, Pictures.checkReference(new FileReference("alice@coffee.com", UUID.randomUUID(), new byte[32], "p",
                Protocol.PICTURE_CONTENT_TYPE, 5000, 4096), "coffee.com", 256 * 1024));
        assertNotNull(Pictures.checkSpacePicture(good, "teapot.com"));
        assertNull(Pictures.checkSpacePicture(good, "coffee.com"));
        assertNull(Pictures.checkSpacePicture(null, "coffee.com"));
    }
}
