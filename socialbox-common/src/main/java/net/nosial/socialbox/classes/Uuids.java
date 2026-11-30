package net.nosial.socialbox.classes;

import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.UUID;

public final class Uuids
{
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Returns a new time-ordered identifier (UUIDv7).
     *
     * @return The identifier.
     */
    public static UUID generate()
    {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        long millis = System.currentTimeMillis();
        for(int i = 0; i < 6; i++)
        {
            bytes[i] = (byte) (millis >>> (40 - 8 * i));
        }

        bytes[6] = (byte) ((bytes[6] & 0x0F) | 0x70);
        bytes[8] = (byte) ((bytes[8] & 0x3F) | 0x80);
        return of(bytes);
    }

    /**
     * Returns the identifier a hash names (UUIDv8): its first 16 bytes with the version and variant bits set.
     *
     * @param hash At least 16 bytes of a hash.
     * @return The identifier.
     */
    public static UUID fromHash(byte[] hash)
    {
        if(hash == null || hash.length < 16)
        {
            throw new IllegalArgumentException("A hash of at least 16 bytes is needed");
        }

        byte[] bytes = java.util.Arrays.copyOf(hash, 16);
        bytes[6] = (byte) ((bytes[6] & 0x0F) | 0x80);
        bytes[8] = (byte) ((bytes[8] & 0x3F) | 0x80);
        return of(bytes);
    }

    /**
     * Returns the identifier of 16 bytes.
     *
     * @param bytes The bytes.
     * @return The identifier.
     */
    public static UUID of(byte[] bytes)
    {
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    /**
     * Returns the 16 bytes of an identifier.
     *
     * @param uuid The identifier.
     * @return The bytes.
     */
    public static byte[] bytes(UUID uuid)
    {
        return ByteBuffer.allocate(16).putLong(uuid.getMostSignificantBits()).putLong(uuid.getLeastSignificantBits()).array();
    }

    /**
     * Returns whether an identifier is usable: present and not the nil UUID.
     *
     * @param uuid The identifier, may be null.
     * @return True if it is a real identifier.
     */
    public static boolean isValid(UUID uuid)
    {
        return uuid != null && (uuid.getMostSignificantBits() != 0 || uuid.getLeastSignificantBits() != 0);
    }

    /**
     * Returns the time a version 7 identifier was made, in milliseconds.
     *
     * @param uuid The identifier.
     * @return The time, or 0 if it is not version 7.
     */
    public static long time(UUID uuid)
    {
        return uuid.version() == 7 ? uuid.getMostSignificantBits() >>> 16 : 0;
    }

    /**
     * Parses an identifier, failing on anything that is not one.
     *
     * @param text The canonical text.
     * @return The identifier.
     * @throws IllegalArgumentException If it is not a UUID.
     */
    public static UUID parse(String text)
    {
        UUID uuid = UUID.fromString(text);
        if(!isValid(uuid))
        {
            throw new IllegalArgumentException("The nil UUID is not an identifier");
        }

        return uuid;
    }
}
