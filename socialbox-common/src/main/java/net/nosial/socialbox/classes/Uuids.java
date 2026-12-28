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

package net.nosial.socialbox.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;

public final class Uuids
{
    /**
     * Returns a new time-ordered identifier (UUIDv7).
     *
     * @return The identifier.
     */
    public static UUID generate()
    {
        byte[] bytes = Cryptography.randomBytes(16);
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

        byte[] bytes = Arrays.copyOf(hash, 16);
        bytes[6] = (byte) ((bytes[6] & 0x0F) | 0x80);
        bytes[8] = (byte) ((bytes[8] & 0x3F) | 0x80);
        return of(bytes);
    }

    /**
     * Returns a new file identifier (UUIDv8). Its first 60 bits are its owner's and the rest are random, so nobody
     * else can host a file again under it. MariaDB refuses to store a version 8 UUID whose ninth byte
     * is 0x80, so no file identifier has that byte.
     *
     * @param owner The owner's prefix, from {@link #fileOwner(byte[], byte[])} or {@link #fileOwner(String)}.
     * @return The identifier.
     */
    public static UUID file(byte[] owner)
    {
        byte[] bytes;
        do
        {
            bytes = Cryptography.randomBytes(16);
        }
        while((bytes[8] & 0x3F) == 0);

        System.arraycopy(owner, 0, bytes, 0, 8);
        bytes[8] = (byte) ((bytes[8] & 0x3F) | 0x80);
        return of(bytes);
    }

    /**
     * Returns whether a file identifier belongs to an owner.
     *
     * @param uuid The identifier.
     * @param owner The owner's prefix.
     * @return True if it does.
     */
    public static boolean isFileOf(UUID uuid, byte[] owner)
    {
        byte[] bytes = uuid == null ? null : bytes(uuid);
        return bytes != null && bytes[8] != (byte) 0x80 && Arrays.equals(Arrays.copyOf(bytes, 8), owner);
    }

    /**
     * Returns the file prefix of an account. It is made from its account id and under its block salt, which both stay the same
     * when it moves, and only its server and its devices know the salt. Nobody else can tell from a uuid whose file it is.
     *
     * @param accountId The account id.
     * @param blockSalt The account's block salt.
     * @return The 8 byte prefix.
     */
    public static byte[] fileOwner(byte[] accountId, byte[] blockSalt)
    {
        return filePrefix(Cryptography.hmac(blockSalt, LpWriter.label(DomainLabel.FILE_OWNER).str("account").lp(accountId).toByteArray()));
    }

    /**
     * Returns the file prefix of a container, from its name, which a space keeps when it moves.
     *
     * @param container The container.
     * @return The 8 byte prefix.
     */
    public static byte[] fileOwner(String container)
    {
        return filePrefix(Cryptography.hash(LpWriter.label(DomainLabel.FILE_OWNER).str("container").str(container).toByteArray()));
    }

    /**
     * Returns the first 8 bytes of a hash with the UUID version bits set.
     *
     * @param hash The hash.
     * @return The 8 byte prefix.
     */
    private static byte[] filePrefix(byte[] hash)
    {
        byte[] prefix = Arrays.copyOf(hash, 8);
        prefix[6] = (byte) ((prefix[6] & 0x0F) | 0x80);
        return prefix;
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
