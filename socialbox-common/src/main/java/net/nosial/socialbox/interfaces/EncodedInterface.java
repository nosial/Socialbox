package net.nosial.socialbox.interfaces;

public interface EncodedInterface
{
    /**
     * Returns the bytes this content was read from.
     *
     * @return The bytes, null for content made here.
     */
    byte[] encoded();

    /**
     * Returns this content with the bytes it was read from.
     *
     * @param bytes The bytes.
     * @return The content.
     */
    EncodedInterface withEncoded(byte[] bytes);
}
