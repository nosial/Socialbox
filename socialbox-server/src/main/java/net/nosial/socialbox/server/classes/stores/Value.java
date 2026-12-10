package net.nosial.socialbox.server.classes.stores;

sealed interface Value
{
    /**
     * Returns the value's size in bytes.
     *
     * @return The size.
     */
    int length();

    /**
     * A value kept in memory.
     *
     * @param bytes The bytes.
     */
    record Inline(byte[] bytes) implements Value
    {
        @Override
        public int length()
        {
            return this.bytes.length;
        }
    }

    /**
     * A value kept in a segment file.
     *
     * @param segment The segment number.
     * @param offset The offset in the segment.
     * @param length The length.
     */
    record Spilled(int segment, long offset, int length) implements Value
    {
    }
}
