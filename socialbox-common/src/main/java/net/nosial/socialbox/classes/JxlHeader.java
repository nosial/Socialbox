package net.nosial.socialbox.classes;

public final class JxlHeader
{
    public static final int MAX_HEADER_BYTES = 64;
    private static final int[] RATIO_NUMERATOR = {0, 1, 12, 4, 3, 16, 5, 2};
    private static final int[] RATIO_DENOMINATOR = {0, 1, 10, 3, 2, 9, 4, 1};

    /**
     * What the header says.
     *
     * @param width The width in pixels.
     * @param height The height in pixels.
     * @param preview Whether the codestream carries a preview frame.
     * @param animated Whether the codestream is an animation.
     */
    public record Info(long width, long height, boolean preview, boolean animated)
    {
    }

    /**
     * Parses the header of a bare codestream.
     *
     * @param data The codestream (only its first {@link #MAX_HEADER_BYTES} bytes are read).
     * @return The header, or null if the data is not a well-formed bare codestream.
     */
    public static Info parse(byte[] data)
    {
        if(data == null || data.length < 3 || (data[0] & 0xFF) != 0xFF || (data[1] & 0xFF) != 0x0A)
        {
            return null;
        }

        try
        {
            BitReader reader = new BitReader(data, 2, Math.min(data.length, MAX_HEADER_BYTES));
            long[] size = readSize(reader);
            if(reader.bool())
            {
                // all_default. no extra fields, so no preview and no animation
                return new Info(size[0], size[1], false, false);
            }

            if(!reader.bool())
            {
                // no extra fields
                return new Info(size[0], size[1], false, false);
            }

            reader.bits(3); // orientation - 1
            if(reader.bool())
            {
                readSize(reader); // intrinsic size
            }

            boolean preview = reader.bool();
            if(preview)
            {
                // The preview header is not parsed, a picture with a preview is refused whatever follows
                return new Info(size[0], size[1], true, false);
            }

            return new Info(size[0], size[1], false, reader.bool());
        }
        catch(IndexOutOfBoundsException e)
        {
            return null;
        }
    }

    /**
     * Reads a {@code SizeHeader}.
     *
     * @return The width and height.
     */
    private static long[] readSize(BitReader reader)
    {
        boolean div8 = reader.bool();
        long height = div8 ? 8L * (1 + reader.bits(5)) : readDimension(reader);
        int ratio = (int) reader.bits(3);
        long width;
        if(ratio == 0)
        {
            width = div8 ? 8L * (1 + reader.bits(5)) : readDimension(reader);
        }
        else
        {
            width = height * RATIO_NUMERATOR[ratio] / RATIO_DENOMINATOR[ratio];
        }

        return new long[]{width, height};
    }

    /**
     * Reads a dimension, {@code U32(1 + u(9), 1 + u(13), 1 + u(18), 1 + u(30))}.
     */
    private static long readDimension(BitReader reader)
    {
        int selector = (int) reader.bits(2);
        int bits = switch(selector)
        {
            case 0 -> 9;
            case 1 -> 13;
            case 2 -> 18;
            default -> 30;
        };

        return 1 + reader.bits(bits);
    }

    /**
     * Reads bits least significant first from a bounded range of bytes.
     */
    private static final class BitReader
    {
        private final byte[] data;
        private final int end;
        private long position;

        private BitReader(byte[] data, int start, int end)
        {
            this.data = data;
            this.end = end;
            this.position = (long) start * 8;
        }

        private boolean bool()
        {
            return this.bits(1) == 1;
        }

        private long bits(int count)
        {
            long value = 0;
            for(int i = 0; i < count; i++)
            {
                int index = (int) (this.position >>> 3);
                if(index >= this.end)
                {
                    throw new IndexOutOfBoundsException("Past the header");
                }

                int bit = (this.data[index] >>> (int) (this.position & 7)) & 1;
                value |= (long) bit << i;
                this.position++;
            }

            return value;
        }
    }
}
