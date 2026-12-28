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
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.VerificationException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Blobs
{
    private static final int TRAILER_LENGTH = Codec.encode(Encoding.MSGPACK, Map.of("sha256", new byte[32])).length;
    private static final int MAX_DESCRIPTOR = 64 * 1024;

    /**
     * Opens a blob's bytes.
     */
    @FunctionalInterface
    public interface Opener
    {
        /**
         * Opens the bytes.
         *
         * @return The stream.
         * @throws IOException If it cannot be opened.
         */
        InputStream open() throws IOException;
    }

    /**
     * A blob to write.
     *
     * @param name Its name, unique in the file.
     * @param contentType Its content type, may be null.
     * @param size Its exact size.
     * @param opener Opens its bytes.
     */
    public record Source(String name, String contentType, long size, Opener opener)
    {
        /**
         * A blob held in memory.
         *
         * @param name The name.
         * @param contentType The content type, may be null.
         * @param data The bytes.
         * @return The source.
         */
        public static Source of(String name, String contentType, byte[] data)
        {
            return new Source(name, contentType, data.length, () -> new ByteArrayInputStream(data));
        }

        /**
         * A blob read from a file.
         *
         * @param name The name.
         * @param contentType The content type, may be null.
         * @param path The file.
         * @return The source.
         * @throws IOException If the file's size cannot be read.
         */
        public static Source of(String name, String contentType, Path path) throws IOException
        {
            return new Source(name, contentType, Files.size(path), () -> Files.newInputStream(path));
        }
    }

    /**
     * A blob found in a file.
     *
     * @param name Its name.
     * @param contentType Its content type, may be null.
     * @param size Its size.
     * @param frame Its section.
     * @param dataOffset Where its first chunk starts, from the start of the sections.
     */
    public record Info(String name, String contentType, long size, FileFormat.Frame frame, long dataOffset)
    {
        /**
         * Returns how many chunks it has.
         *
         * @return The count.
         */
        public long chunks()
        {
            return chunkCount(this.size);
        }
    }

    /**
     * Returns how many chunks a blob of a size has (at least one, which may be empty).
     *
     * @param size The size.
     * @return The count.
     */
    public static long chunkCount(long size)
    {
        return Math.max(1, (size + FileFormat.CHUNK_SIZE - 1) / FileFormat.CHUNK_SIZE);
    }

    /**
     * Writes a BLOB section, frame included, streaming the bytes.
     *
     * @param out Where to write, positioned at the section.
     * @param header The file's header.
     * @param fileKey The file key, null in the clear.
     * @param offset The section's offset from the start of the sections.
     * @param source The blob.
     * @return The section's frame.
     * @throws IOException If writing or reading the source fails, or the source is not of its declared size.
     */
    public static FileFormat.Frame write(WritableByteChannel out, FileFormat.Header header, byte[] fileKey, long offset, Source source) throws IOException
    {
        Map<String, Object> descriptor = new LinkedHashMap<>();
        descriptor.put("name", source.name());
        descriptor.put("type", source.contentType() == null ? "" : source.contentType());
        descriptor.put("size", source.size());
        byte[] described = Codec.encode(Encoding.MSGPACK, descriptor);
        byte[] sealedDescriptor = fileKey == null ? described : Cryptography.seal(fileKey, described, FileFormat.aad(header, FileFormat.TAG_BLOB, offset,
                -1, false));
        long chunks = chunkCount(source.size());
        int tag = fileKey == null ? 0 : Cryptography.SEAL_OVERHEAD;
        long length = 4 + sealedDescriptor.length + chunks * (4 + tag) + source.size() + 4 + TRAILER_LENGTH + tag;
        writeFully(out, ByteBuffer.wrap(FileFormat.frame(FileFormat.TAG_BLOB, length)));
        writeFully(out, ByteBuffer.allocate(4).putInt(sealedDescriptor.length).flip());
        writeFully(out, ByteBuffer.wrap(sealedDescriptor));

        MessageDigest digest = sha256();
        try(InputStream in = source.opener().open())
        {
            long remaining = source.size();
            for(long i = 0; i < chunks; i++)
            {
                byte[] chunk = in.readNBytes((int) Math.min(FileFormat.CHUNK_SIZE, remaining));
                if(chunk.length != Math.min(FileFormat.CHUNK_SIZE, remaining))
                {
                    throw new IOException("The blob " + source.name() + " is shorter than its declared size");
                }

                remaining -= chunk.length;
                digest.update(chunk);
                byte[] stored = fileKey == null ? chunk : Cryptography.seal(fileKey, chunk, FileFormat.aad(header, FileFormat.TAG_BLOB, offset, i,
                        i == chunks - 1));
                writeFully(out, ByteBuffer.allocate(4).putInt(stored.length).flip());
                writeFully(out, ByteBuffer.wrap(stored));
            }

            if(in.read() >= 0)
            {
                throw new IOException("The blob " + source.name() + " is longer than its declared size");
            }
        }

        byte[] trailer = Codec.encode(Encoding.MSGPACK, Map.of("sha256", digest.digest()));
        byte[] stored = fileKey == null ? trailer : Cryptography.seal(fileKey, trailer, FileFormat.aad(header, FileFormat.TAG_BLOB, offset, chunks, true));
        writeFully(out, ByteBuffer.allocate(4).putInt(stored.length).flip());
        writeFully(out, ByteBuffer.wrap(stored));
        return new FileFormat.Frame(FileFormat.TAG_BLOB, offset, length);
    }

    /**
     * Reads a BLOB section's descriptor.
     *
     * @param channel The file.
     * @param header The file's header.
     * @param fileKey The file key, null in the clear.
     * @param frame The section.
     * @return The blob.
     * @throws IOException If reading fails.
     */
    public static Info read(SeekableByteChannel channel, FileFormat.Header header, byte[] fileKey, FileFormat.Frame frame) throws IOException
    {
        long start = header.length() + frame.offset() + FileFormat.FRAME;
        int length = FileFormat.readFully(channel, start, 4).getInt();
        if(length < 0 || length > MAX_DESCRIPTOR || 4L + length > frame.length())
        {
            throw new IllegalArgumentException("Malformed blob");
        }

        byte[] stored = FileFormat.readFully(channel, start + 4, length).array();
        byte[] plain = fileKey == null ? stored : Cryptography.unseal(fileKey, stored, FileFormat.aad(header, FileFormat.TAG_BLOB, frame.offset(), -1,
                false));
        Map<?, ?> descriptor = Codec.decode(Encoding.MSGPACK, plain, Map.class);
        if(descriptor == null || !(descriptor.get("name") instanceof String name) || !(descriptor.get("size") instanceof Number size) ||
                size.longValue() < 0)
        {
            throw new IllegalArgumentException("Malformed blob");
        }

        int tag = fileKey == null ? 0 : Cryptography.SEAL_OVERHEAD;
        long expected = 4 + length + chunkCount(size.longValue()) * (4 + tag) + size.longValue() + 4 + TRAILER_LENGTH + tag;
        if(expected != frame.length())
        {
            throw new IllegalArgumentException("Malformed blob");
        }

        String type = descriptor.get("type") instanceof String text && !text.isEmpty() ? text : null;
        return new Info(name, type, size.longValue(), frame, frame.offset() + FileFormat.FRAME + 4 + length);
    }

    /**
     * Opens a blob's bytes as a stream, reading one chunk at a time and checking each; the whole blob is checked
     * against its trailer when the stream reaches its end.
     *
     * @param channel The file; it is read at positions, so it may be shared with other readers while it is open.
     * @param header The file's header.
     * @param fileKey The file key, null in the clear.
     * @param info The blob.
     * @return The stream.
     */
    public static InputStream open(SeekableByteChannel channel, FileFormat.Header header, byte[] fileKey, Info info)
    {
        return new InputStream()
        {
            private final MessageDigest digest = sha256();
            private long chunk;
            private long position = header.length() + info.dataOffset();
            private byte[] current = new byte[0];
            private int index;
            private long read;
            private boolean finished;

            @Override
            public int read() throws IOException
            {
                byte[] one = new byte[1];
                return this.read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
            }

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException
            {
                if(length == 0)
                {
                    return 0;
                }

                while(this.index >= this.current.length)
                {
                    if(this.finished)
                    {
                        return -1;
                    }

                    this.next();
                }

                int count = Math.min(length, this.current.length - this.index);
                System.arraycopy(this.current, this.index, buffer, offset, count);
                this.index += count;
                return count;
            }

            private void next() throws IOException
            {
                long chunks = info.chunks();
                synchronized(channel)
                {
                    if(this.chunk < chunks)
                    {
                        byte[] stored = this.readLengthPrefixed();
                        boolean last = this.chunk == chunks - 1;
                        byte[] plain = fileKey == null ? stored : unseal(fileKey, stored, FileFormat.aad(header, FileFormat.TAG_BLOB, info.frame().offset(),
                                this.chunk, last));
                        long expected = Math.min(FileFormat.CHUNK_SIZE, info.size() - this.chunk * FileFormat.CHUNK_SIZE);
                        if(plain.length != Math.max(0, expected))
                        {
                            throw new VerificationException(VerificationException.Reason.INTEGRITY, "A blob chunk has the wrong size");
                        }

                        this.digest.update(plain);
                        this.read += plain.length;
                        this.current = plain;
                        this.index = 0;
                        this.chunk++;
                        return;
                    }

                    byte[] stored = this.readLengthPrefixed();
                    byte[] plain = fileKey == null ? stored : unseal(fileKey, stored, FileFormat.aad(header, FileFormat.TAG_BLOB, info.frame().offset(),
                            chunks, true));
                    Map<?, ?> trailer = Codec.decode(Encoding.MSGPACK, plain, Map.class);
                    if(this.read != info.size() || trailer == null || !(trailer.get("sha256") instanceof byte[] sha256) ||
                            !MessageDigest.isEqual(sha256, this.digest.digest()))
                    {
                        throw new VerificationException(VerificationException.Reason.INTEGRITY, "The blob " + info.name() + " does not match its hash");
                    }

                    this.finished = true;
                    this.current = new byte[0];
                    this.index = 0;
                }
            }

            private byte[] readLengthPrefixed() throws IOException
            {
                int length = FileFormat.readFully(channel, this.position, 4).getInt();
                if(length < 0 || length > FileFormat.CHUNK_SIZE + Cryptography.SEAL_OVERHEAD + 64)
                {
                    throw new IllegalArgumentException("Malformed blob chunk");
                }

                byte[] bytes = FileFormat.readFully(channel, this.position + 4, length).array();
                this.position += 4 + length;
                return bytes;
            }
        };
    }

    /**
     * Reads a whole blob into memory (for small blobs).
     *
     * @param channel The file.
     * @param header The file's header.
     * @param fileKey The file key, null in the clear.
     * @param info The blob.
     * @return The bytes.
     */
    public static byte[] readAll(SeekableByteChannel channel, FileFormat.Header header, byte[] fileKey, Info info)
    {
        if(info.size() > Integer.MAX_VALUE - 16)
        {
            throw new IllegalArgumentException("The blob " + info.name() + " is too large to hold in memory; stream it");
        }

        try(InputStream in = open(channel, header, fileKey, info))
        {
            byte[] data = in.readAllBytes();
            if(data.length != info.size())
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, "The blob " + info.name() + " is cut short");
            }

            return data;
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Unseals encrypted and authenticated bytes, verifying them against the supplied additional authenticated data.
     *
     * @param fileKey The file key used to unseal the bytes.
     * @param sealed The sealed bytes to unseal.
     * @param aad The additional authenticated data that must match the sealed bytes.
     * @return The unsealed bytes.
     */
    private static byte[] unseal(byte[] fileKey, byte[] sealed, byte[] aad)
    {
        try
        {
            return Cryptography.unseal(fileKey, sealed, aad);
        }
        catch(CryptographyException e)
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, "A blob was changed, cut short or moved", e);
        }
    }

    /**
     * Writes all remaining bytes from the buffer to the channel.
     *
     * @param out The channel to write to.
     * @param buffer The buffer whose remaining bytes are written; its position is advanced to its limit.
     * @throws IOException If writing to the channel fails.
     */
    static void writeFully(WritableByteChannel out, ByteBuffer buffer) throws IOException
    {
        while(buffer.hasRemaining())
        {
            out.write(buffer);
        }
    }

    /**
     * Returns a new message digest for the SHA-256 algorithm.
     *
     * @return The SHA-256 message digest.
     */
    private static MessageDigest sha256()
    {
        try
        {
            return MessageDigest.getInstance("SHA-256");
        }
        catch(NoSuchAlgorithmException e)
        {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Returns whether two byte arrays are equal in constant time.
     *
     * @param a One.
     * @param b The other.
     * @return True if equal.
     */
    static boolean same(byte[] a, byte[] b)
    {
        return MessageDigest.isEqual(a, b) && Arrays.equals(a, b);
    }
}
