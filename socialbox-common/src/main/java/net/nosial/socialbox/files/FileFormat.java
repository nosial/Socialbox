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

package net.nosial.socialbox.files;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.interfaces.FileKey;

import java.io.DataInput;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class FileFormat
{
    public static final byte[] MAGIC = {'S', 'B', 'O', 'X', 0x0D, 0x0A, 0x1A, 0x0A};
    public static final int VERSION = 1;
    public static final int FLAG_ENCRYPTED = 1;
    public static final int FLAG_ARCHIVE = 2;
    private static final int KNOWN_FLAGS = FLAG_ENCRYPTED | FLAG_ARCHIVE;
    public static final int TAG_END = 0;
    public static final int TAG_OBJECT = 1;
    public static final int TAG_BLOB = 2;
    public static final int TAG_CHECKPOINT = 3;
    public static final int TAG_FOOTER = 4;
    public static final int TAG_BLOCK = 5;
    public static final int CHUNK_SIZE = 64 * 1024;
    public static final String CIPHER = "chacha20-poly1305";
    public static final String KDF = "argon2id";
    public static final int FRAME = 9;
    private static final int MAX_MIME = 256;
    private static final int MAX_PROPERTIES = 1024 * 1024;

    /**
     * A file's header.
     *
     * @param version The format version.
     * @param flags The flags.
     * @param mime The MIME type.
     * @param properties The cleartext properties.
     * @param bytes The header's exact bytes; sections start right after them.
     */
    public record Header(int version, int flags, String mime, Map<String, Object> properties, byte[] bytes)
    {
        /**
         * Returns whether the file is encrypted.
         *
         * @return True if encrypted.
         */
        public boolean isEncrypted()
        {
            return (this.flags & FLAG_ENCRYPTED) != 0;
        }

        /**
         * Returns whether the file is an archive.
         *
         * @return True for an archive.
         */
        public boolean isArchive()
        {
            return (this.flags & FLAG_ARCHIVE) != 0;
        }

        /**
         * Returns the size of the header in bytes, where the sections start.
         *
         * @return The size.
         */
        public int length()
        {
            return this.bytes.length;
        }

        /**
         * Returns the file's identity, which every sealed section is bound to.
         *
         * @return The 16 bytes.
         */
        public byte[] fileUuid()
        {
            return this.properties.get("file_uuid") instanceof byte[] uuid ? uuid : new byte[0];
        }
    }

    /**
     * A section's frame as found in a file, without its payload.
     *
     * @param tag The tag.
     * @param offset The frame's offset from the start of the sections.
     * @param length The payload's length.
     */
    public record Frame(int tag, long offset, long length)
    {
        /**
         * Returns the offset just past the section.
         *
         * @return The offset.
         */
        public long end()
        {
            return this.offset + FRAME + this.length;
        }
    }

    /**
     * Builds a header with a new {@code file_uuid}.
     *
     * @param flags The flags.
     * @param mime The MIME type.
     * @param properties The cleartext properties.
     * @return The header.
     */
    public static Header header(int flags, String mime, Map<String, Object> properties)
    {
        return header(flags, mime, properties, 0);
    }

    /**
     * Builds a header with a new {@code file_uuid}, padded to a size so it can be rewritten in place later (an
     * archive's locks change without moving its sections).
     *
     * @param flags The flags.
     * @param mime The MIME type.
     * @param properties The cleartext properties.
     * @param size The size to pad to, 0 for none.
     * @return The header.
     */
    public static Header header(int flags, String mime, Map<String, Object> properties, int size)
    {
        Map<String, Object> all = new LinkedHashMap<>(properties == null ? Map.of() : properties);
        all.putIfAbsent("file_uuid", Cryptography.randomBytes(16));
        return encodeHeader(flags, mime, all, size);
    }

    /**
     * Encodes a header as it is, padded to a size when one is given.
     *
     * @param flags The flags.
     * @param mime The MIME type.
     * @param properties The properties, {@code file_uuid} included.
     * @param size The size to pad to, 0 for none.
     * @return The header.
     */
    public static Header encodeHeader(int flags, String mime, Map<String, Object> properties, int size)
    {
        if((flags & ~KNOWN_FLAGS) != 0)
        {
            throw new IllegalArgumentException("Unknown file flags " + flags);
        }

        byte[] mimeBytes = mime.getBytes(StandardCharsets.UTF_8);
        Map<String, Object> all = new LinkedHashMap<>(properties);
        all.remove("pad");
        byte[] propertyBytes = Codec.encode(Encoding.MSGPACK, all);
        int fixed = MAGIC.length + 2 + 2 + 2 + mimeBytes.length + 4;
        if(size > 0)
        {
            // A "pad" property of zeros fills the header to its size; msgpack bin needs 2, 3 or 5 bytes of prefix
            int room = size - fixed - propertyBytes.length;
            if(room < 8)
            {
                throw new IllegalArgumentException("The header does not fit in " + size + " bytes");
            }

            int padding = room - 1 - 5;
            all.put("pad", new byte[padding]);
            propertyBytes = Codec.encode(Encoding.MSGPACK, all);
            int over = fixed + propertyBytes.length - size;
            if(over != 0)
            {
                all.put("pad", new byte[padding - over]);
                propertyBytes = Codec.encode(Encoding.MSGPACK, all);
            }

            if(fixed + propertyBytes.length != size)
            {
                throw new IllegalStateException("The header could not be padded");
            }
        }

        ByteBuffer buffer = ByteBuffer.allocate(fixed + propertyBytes.length);
        buffer.put(MAGIC).putShort((short) VERSION).putShort((short) flags).putShort((short) mimeBytes.length).put(mimeBytes)
                .putInt(propertyBytes.length).put(propertyBytes);
        all.remove("pad");
        return new Header(VERSION, flags, mime, Map.copyOf(all), buffer.array());
    }

    /**
     * Reads a header.
     *
     * @param in The input, at the start of the file.
     * @return The header.
     * @throws IOException If reading fails.
     * @throws IllegalArgumentException If it is not a Socialbox file.
     */
    @SuppressWarnings("unchecked")
    public static Header readHeader(DataInput in) throws IOException
    {
        byte[] magic = new byte[MAGIC.length];
        in.readFully(magic);
        if(!Arrays.equals(magic, MAGIC))
        {
            throw new IllegalArgumentException("Not a Socialbox file");
        }

        int version = in.readUnsignedShort();
        if(version != VERSION)
        {
            throw new IllegalArgumentException("Unsupported Socialbox file version " + version);
        }

        int flags = in.readUnsignedShort();
        if((flags & ~KNOWN_FLAGS) != 0)
        {
            throw new IllegalArgumentException("Unknown Socialbox file flags " + flags);
        }

        int mimeLength = in.readUnsignedShort();
        if(mimeLength > MAX_MIME)
        {
            throw new IllegalArgumentException("Malformed Socialbox file header");
        }

        byte[] mime = new byte[mimeLength];
        in.readFully(mime);
        int propertiesLength = in.readInt();
        if(propertiesLength < 0 || propertiesLength > MAX_PROPERTIES)
        {
            throw new IllegalArgumentException("Malformed Socialbox file header");
        }

        byte[] properties = new byte[propertiesLength];
        in.readFully(properties);
        Map<String, Object> decoded = Codec.decode(Encoding.MSGPACK, properties, Map.class);
        Map<String, Object> clean = new LinkedHashMap<>(decoded == null ? Map.of() : decoded);
        clean.remove("pad");
        ByteBuffer bytes = ByteBuffer.allocate(MAGIC.length + 6 + mimeLength + 4 + propertiesLength);
        bytes.put(magic).putShort((short) version).putShort((short) flags).putShort((short) mimeLength).put(mime).putInt(propertiesLength).put(properties);
        if(!(clean.get("file_uuid") instanceof byte[] uuid) || uuid.length != 16)
        {
            throw new IllegalArgumentException("The Socialbox file has no file_uuid");
        }

        return new Header(version, flags, new String(mime, StandardCharsets.UTF_8), Map.copyOf(clean), bytes.array());
    }

    /**
     * Reads a header from a channel at its start.
     *
     * @param channel The channel.
     * @return The header.
     * @throws IOException If reading fails.
     */
    public static Header readHeader(SeekableByteChannel channel) throws IOException
    {
        channel.position(0);
        return readHeader(new DataInputStream(Channels.newInputStream(channel)));
    }

    /**
     * Encodes a section's frame.
     *
     * @param tag The tag.
     * @param length The payload's length.
     * @return The 9 bytes.
     */
    public static byte[] frame(int tag, long length)
    {
        return ByteBuffer.allocate(FRAME).put((byte) tag).putLong(length).array();
    }

    /**
     * Reads the frame at an offset of the sections.
     *
     * @param channel The file.
     * @param header The file's header.
     * @param offset The offset from the start of the sections.
     * @param end The offset the sections end at.
     * @return The frame.
     * @throws IOException If reading fails.
     * @throws IllegalArgumentException If the frame is cut short or points past the end.
     */
    public static Frame readFrame(SeekableByteChannel channel, Header header, long offset, long end) throws IOException
    {
        if(offset + FRAME > end)
        {
            throw new IllegalArgumentException("Truncated Socialbox file section");
        }

        ByteBuffer frame = readFully(channel, header.length() + offset, FRAME);
        int tag = frame.get() & 0xFF;
        long length = frame.getLong();
        if(length < 0 || offset + FRAME + length > end)
        {
            throw new IllegalArgumentException("Truncated Socialbox file section");
        }

        return new Frame(tag, offset, length);
    }

    /**
     * Reads a section's payload.
     *
     * @param channel The file.
     * @param header The file's header.
     * @param frame The section.
     * @param max The largest payload accepted.
     * @return The payload.
     * @throws IOException If reading fails.
     */
    public static byte[] readPayload(SeekableByteChannel channel, Header header, Frame frame, long max) throws IOException
    {
        if(frame.length() > max || frame.length() > Integer.MAX_VALUE - 16)
        {
            throw new IllegalArgumentException("A Socialbox file section is larger than allowed");
        }

        return readFully(channel, header.length() + frame.offset() + FRAME, (int) frame.length()).array();
    }

    /**
     * Reads bytes at a position.
     *
     * @param channel The file.
     * @param position The absolute position.
     * @param length How many bytes.
     * @return The bytes.
     * @throws IOException If reading fails or the file ends first.
     */
    public static ByteBuffer readFully(SeekableByteChannel channel, long position, int length) throws IOException
    {
        ByteBuffer buffer = ByteBuffer.allocate(length);
        if(channel instanceof FileChannel file)
        {
            // Positional reads leave the channel's position alone, so readers never disturb each other or a writer
            while(buffer.hasRemaining())
            {
                if(file.read(buffer, position + buffer.position()) < 0)
                {
                    throw new EOFException("The file ends before " + (position + length));
                }
            }

            return buffer.flip();
        }

        synchronized(channel)
        {
            channel.position(position);
            while(buffer.hasRemaining())
            {
                if(channel.read(buffer) < 0)
                {
                    throw new EOFException("The file ends before " + (position + length));
                }
            }
        }

        return buffer.flip();
    }

    /**
     * Writes bytes at a position without moving the channel's position, so concurrent positional writers and readers
     * never disturb each other.
     *
     * @param channel The file.
     * @param position The absolute position.
     * @param bytes The bytes.
     * @throws IOException If writing fails.
     */
    public static void writeFully(FileChannel channel, long position, byte[] bytes) throws IOException
    {
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        while(buffer.hasRemaining())
        {
            channel.write(buffer, position + buffer.position());
        }
    }

    /**
     * Replaces a file's contents atomically, the bytes are written to a sibling temporary file, forced to the disk,
     * and moved over the file, so a crash leaves either the old contents or the new, never a torn or empty file.
     *
     * @param path The file.
     * @param bytes The new contents.
     * @throws IOException If writing fails.
     */
    public static void writeAtomically(Path path, byte[] bytes) throws IOException
    {
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        try(FileChannel channel = FileChannel.open(temporary, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE))
        {
            writeFully(channel, 0, bytes);
            channel.force(true);
        }

        Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /**
     * Builds the properties that lock a new file key, one wrap per lock.
     *
     * @param fileKey The file key.
     * @param mime The file's MIME type.
     * @param locks The locks.
     * @return The {@code protection} property.
     */
    public static Map<String, Object> protect(byte[] fileKey, String mime, List<FileKey> locks)
    {
        List<Map<String, Object>> wraps = new ArrayList<>();
        for(FileKey lock : locks)
        {
            Map<String, Object> wrap = new LinkedHashMap<>();
            switch(lock)
            {
                case FileKey.Password password ->
                {
                    byte[] salt = Cryptography.randomBytes(16);
                    byte[] kek = Cryptography.fileKey(password.password(), salt);
                    wrap.put("type", "password");
                    wrap.put("kdf", KDF);
                    wrap.put("iterations", Cryptography.ARGON2_ITERATIONS);
                    wrap.put("memory", Cryptography.ARGON2_MEMORY_KB);
                    wrap.put("salt", salt);
                    wrap.put("key", Cryptography.seal(kek, fileKey, keyAad(mime, "password")));
                }
                case FileKey.Secret secret ->
                {
                    wrap.put("type", "secret");
                    wrap.put("id", secret.id());
                    wrap.put("key", Cryptography.seal(secret.key(), fileKey, keyAad(mime, secret.id())));
                }
            }

            wraps.add(wrap);
        }

        Map<String, Object> protection = new LinkedHashMap<>();
        protection.put("cipher", CIPHER);
        protection.put("wraps", wraps);
        return protection;
    }

    /**
     * Unwraps a file's key with one of its locks.
     *
     * @param header The header.
     * @param key The key offered.
     * @return The file key.
     * @throws CryptographyException If the key opens none of the wraps.
     */
    public static byte[] unlock(Header header, FileKey key)
    {
        if(!(header.properties().get("protection") instanceof Map<?, ?> protection) || !CIPHER.equals(protection.get("cipher")) ||
                !(protection.get("wraps") instanceof List<?> wraps))
        {
            throw new CryptographyException("The file uses unsupported protection");
        }

        if(key == null)
        {
            throw new CryptographyException("The file is encrypted; a password or key is needed");
        }

        for(Object entry : wraps)
        {
            if(!(entry instanceof Map<?, ?> wrap) || !(wrap.get("key") instanceof byte[] wrapped))
            {
                continue;
            }

            try
            {
                if(key instanceof FileKey.Password password && "password".equals(wrap.get("type")) && KDF.equals(wrap.get("kdf")) &&
                        wrap.get("salt") instanceof byte[] salt && wrap.get("iterations") instanceof Number iterations &&
                        iterations.longValue() == Cryptography.ARGON2_ITERATIONS && wrap.get("memory") instanceof Number memory &&
                        memory.longValue() == Cryptography.ARGON2_MEMORY_KB)
                {
                    byte[] kek = Cryptography.fileKey(password.password(), salt);
                    return Cryptography.unseal(kek, wrapped, keyAad(header.mime(), "password"));
                }

                if(key instanceof FileKey.Secret secret && "secret".equals(wrap.get("type")) && secret.id().equals(wrap.get("id")))
                {
                    return Cryptography.unseal(secret.key(), wrapped, keyAad(header.mime(), secret.id()));
                }
            }
            catch(CryptographyException ignored)
            {
                // Not this wrap
            }
        }

        throw new CryptographyException("Wrong password or key, or a corrupted file");
    }

    /**
     * Returns the ids of the secret keys that lock a file, so a reader knows which key to offer.
     *
     * @param header The header.
     * @return The ids.
     */
    public static List<String> secretIds(Header header)
    {
        List<String> ids = new ArrayList<>();
        if(header.properties().get("protection") instanceof Map<?, ?> protection && protection.get("wraps") instanceof List<?> wraps)
        {
            for(Object entry : wraps)
            {
                if(entry instanceof Map<?, ?> wrap && "secret".equals(wrap.get("type")) && wrap.get("id") instanceof String id)
                {
                    ids.add(id);
                }
            }
        }

        return ids;
    }

    /**
     * Returns what a sealed payload is bound to,
     * {@code label(file-section) || str(mime) || int(flags) || lp(file_uuid) || int(tag) || int(offset) || int(chunk)
     * || bool(last)}, where the offset is the section frame's offset from the end of the header, and the chunk is -1
     * for a section's own payload (or a blob's descriptor).
     *
     * @param header The file's header.
     * @param tag The section's tag.
     * @param offset The section's offset.
     * @param chunk The chunk's index, -1 for none.
     * @param last Whether this is a blob's last chunk.
     * @return The associated data.
     */
    public static byte[] aad(Header header, int tag, long offset, long chunk, boolean last)
    {
        return LpWriter.label(DomainLabel.FILE_SECTION).str(header.mime()).integer(header.flags()).lp(header.fileUuid()).integer(tag)
                .integer(offset).integer(chunk).bool(last).toByteArray();
    }

    /**
     * Seals a section payload.
     *
     * @param fileKey The file key.
     * @param header The header.
     * @param tag The section's tag.
     * @param offset The section's offset.
     * @param plaintext The plaintext.
     * @return The sealed payload.
     */
    public static byte[] seal(byte[] fileKey, Header header, int tag, long offset, byte[] plaintext)
    {
        return Cryptography.seal(fileKey, plaintext, aad(header, tag, offset, -1, false));
    }

    /**
     * Opens a sealed section payload.
     *
     * @param fileKey The file key.
     * @param header The header.
     * @param tag The section's tag.
     * @param offset The section's offset.
     * @param sealed The sealed payload.
     * @return The plaintext.
     * @throws CryptographyException If it was changed or moved.
     */
    public static byte[] open(byte[] fileKey, Header header, int tag, long offset, byte[] sealed)
    {
        return Cryptography.unseal(fileKey, sealed, aad(header, tag, offset, -1, false));
    }

    /**
     * Returns the associated data used to bind a wrapped file key to the file MIME type and lock id.
     *
     * @param mime The file's MIME type.
     * @param id The lock id.
     * @return The associated data.
     */
    private static byte[] keyAad(String mime, String id)
    {
        return LpWriter.label(DomainLabel.FILE_KEY).str(mime).str(id).toByteArray();
    }
}
