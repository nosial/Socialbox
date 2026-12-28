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
import net.nosial.socialbox.interfaces.FileKey;

import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.SeekableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record SocialboxFileFormat(String mime, Map<String, Object> properties, byte[] object, Map<String, Blob> blobs)
{
    public static final String MAIL = "socialbox/mail";
    public static final String MAIL_EXTENSION = ".sbm";
    public static final String CONTACT = "socialbox/contact";
    public static final String CONTACT_EXTENSION = ".sbc";
    public static final String AUTHKEY = "socialbox/authkey";
    public static final String AUTHKEY_EXTENSION = ".sbkey";
    public static final String ARCHIVE = "socialbox/archive";
    public static final String ARCHIVE_EXTENSION = ".sba";
    public static final String OBJECT_PREFIX = "socialbox/x-";
    public static final String OBJECT_EXTENSION = ".sbx";
    private static final long MAX_OBJECT = 64L * 1024 * 1024;

    /**
     * A blob held in memory.
     *
     * @param contentType Its content type, may be null.
     * @param data Its bytes.
     */
    public record Blob(String contentType, byte[] data)
    {
    }

    /**
     * Normalizes the maps.
     */
    public SocialboxFileFormat
    {
        Map<String, Object> clean = new LinkedHashMap<>(properties == null ? Map.of() : properties);
        clean.remove("protection");
        clean.remove("file_uuid");
        properties = Map.copyOf(clean);
        blobs = blobs == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(blobs));
    }

    /**
     * Makes a file of an object.
     *
     * @param mime The MIME type.
     * @param properties The cleartext properties, may be null.
     * @param object The object.
     * @param blobs The blobs, may be null.
     * @return The file.
     */
    public static SocialboxFileFormat of(String mime, Map<String, Object> properties, Object object, Map<String, Blob> blobs)
    {
        return new SocialboxFileFormat(mime, properties, Codec.encode(Encoding.MSGPACK, object), blobs);
    }

    /**
     * Returns the conventional file name extension of a type.
     *
     * @param mime The MIME type.
     * @return The extension, with its dot.
     */
    public static String extension(String mime)
    {
        return switch(mime)
        {
            case MAIL -> MAIL_EXTENSION;
            case CONTACT -> CONTACT_EXTENSION;
            case AUTHKEY -> AUTHKEY_EXTENSION;
            case ARCHIVE -> ARCHIVE_EXTENSION;
            default -> OBJECT_EXTENSION;
        };
    }

    /**
     * Decodes the object.
     *
     * @param type The object's type.
     * @param <T> The object's type.
     * @return The object.
     */
    public <T> T object(Class<T> type)
    {
        return Codec.decode(Encoding.MSGPACK, this.object, type);
    }

    /**
     * Requires the file to be of a type.
     *
     * @param mime The expected MIME type.
     * @return This file.
     * @throws IllegalArgumentException Otherwise.
     */
    public SocialboxFileFormat require(String mime)
    {
        if(!mime.equals(this.mime))
        {
            throw new IllegalArgumentException(String.format("Expected a %s file, got %s", mime, this.mime));
        }

        return this;
    }

    // Writing

    /**
     * Encodes the file, encrypted under the given locks (any one of which opens it), or in the clear without any.
     *
     * @param locks The locks, may be empty.
     * @return The file's bytes.
     */
    public byte[] toBytes(List<FileKey> locks)
    {
        try(MemoryChannel channel = new MemoryChannel())
        {
            write(channel, this.mime, this.properties, this.object, this.blobSources(), locks);
            return channel.toByteArray();
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Encodes the file with a password, or in the clear when the password is null.
     *
     * @param password The password, may be null.
     * @return The file's bytes.
     */
    public byte[] toBytes(String password)
    {
        return this.toBytes(password == null ? List.of() : List.of(FileKey.password(password)));
    }

    /**
     * Saves the file, readable only by its owner where the file system allows; it is written beside its path and moved
     * into place, so a crash never leaves half a file.
     *
     * @param path The path.
     * @param locks The locks, may be empty.
     * @throws IOException If writing fails.
     */
    public void save(Path path, List<FileKey> locks) throws IOException
    {
        write(path, this.mime, this.properties, this.object, this.blobSources(), locks);
    }

    /**
     * Writes a file to disk as a stream, the object and blobs read from their sources chunk by chunk, so a file with
     * blobs of any size never has to fit in memory. It is written beside the path, synced and moved into place.
     *
     * @param path The path.
     * @param mime The MIME type.
     * @param properties The cleartext properties, may be null.
     * @param object The object, MessagePack encoded.
     * @param blobs The blobs.
     * @param locks The locks, may be empty for a file in the clear.
     * @throws IOException If writing or reading a blob fails.
     */
    public static void write(Path path, String mime, Map<String, Object> properties, byte[] object, List<Blobs.Source> blobs, List<FileKey> locks)
            throws IOException
    {
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        try(FileChannel channel = FileChannel.open(temporary, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE))
        {
            write(channel, mime, properties, object, blobs, locks);
            channel.force(true);
        }

        try
        {
            Files.setPosixFilePermissions(temporary, PosixFilePermissions.fromString("rw-------"));
        }
        catch(UnsupportedOperationException ignored)
        {
            // Not a POSIX file system
        }

        Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /**
     * Writes a file to a channel as a stream.
     *
     * @param channel The channel, positioned at the start.
     * @param mime The MIME type.
     * @param properties The cleartext properties, may be null.
     * @param object The object, MessagePack encoded.
     * @param blobs The blobs, may be null.
     * @param locks The locks, may be empty.
     * @throws IOException If writing fails.
     */
    public static void write(WritableByteChannel channel, String mime, Map<String, Object> properties, byte[] object, List<Blobs.Source> blobs,
                             List<FileKey> locks) throws IOException
    {
        Map<String, Object> all = new LinkedHashMap<>(properties == null ? Map.of() : properties);
        byte[] fileKey = null;
        int flags = 0;
        if(locks != null && !locks.isEmpty())
        {
            fileKey = Cryptography.randomBytes(Cryptography.KEY_LENGTH);
            all.put("protection", FileFormat.protect(fileKey, mime, locks));
            flags |= FileFormat.FLAG_ENCRYPTED;
        }

        FileFormat.Header header = FileFormat.header(flags, mime, all);
        Blobs.writeFully(channel, ByteBuffer.wrap(header.bytes()));
        long offset = 0;
        byte[] payload = fileKey == null ? object : FileFormat.seal(fileKey, header, FileFormat.TAG_OBJECT, offset, object);
        Blobs.writeFully(channel, ByteBuffer.wrap(FileFormat.frame(FileFormat.TAG_OBJECT, payload.length)));
        Blobs.writeFully(channel, ByteBuffer.wrap(payload));
        offset += FileFormat.FRAME + payload.length;
        long sections = 1;
        Set<String> names = new HashSet<>();
        for(Blobs.Source blob : blobs == null ? List.<Blobs.Source>of() : blobs)
        {
            if(!names.add(blob.name()))
            {
                throw new IllegalArgumentException("Two blobs are named " + blob.name());
            }

            offset = Blobs.write(channel, header, fileKey, offset, blob).end();
            sections++;
        }

        byte[] end = Codec.encode(Encoding.MSGPACK, Map.of("sections", sections));
        byte[] sealedEnd = fileKey == null ? end : FileFormat.seal(fileKey, header, FileFormat.TAG_END, offset, end);
        Blobs.writeFully(channel, ByteBuffer.wrap(FileFormat.frame(FileFormat.TAG_END, sealedEnd.length)));
        Blobs.writeFully(channel, ByteBuffer.wrap(sealedEnd));
    }

    private List<Blobs.Source> blobSources()
    {
        List<Blobs.Source> sources = new ArrayList<>();
        this.blobs.forEach((name, blob) -> sources.add(Blobs.Source.of(name, blob.contentType(), blob.data())));
        return sources;
    }

    // Reading

    /**
     * Reads a file's header without opening it, its type, its properties and how it is locked. Works for every
     * Socialbox file, archives included.
     *
     * @param bytes The file's bytes (or at least its start).
     * @return The header.
     */
    public static FileFormat.Header peek(byte[] bytes)
    {
        try
        {
            return FileFormat.readHeader(new DataInputStream(new ByteArrayInputStream(bytes)));
        }
        catch(EOFException e)
        {
            throw new IllegalArgumentException("Truncated Socialbox file");
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Reads a file's header from disk without reading the rest. Works for every Socialbox file, archives of any size
     * included.
     *
     * @param path The file.
     * @return The header.
     * @throws IOException If reading fails.
     */
    public static FileFormat.Header peek(Path path) throws IOException
    {
        try(FileChannel channel = FileChannel.open(path, StandardOpenOption.READ))
        {
            return FileFormat.readHeader(channel);
        }
        catch(EOFException e)
        {
            throw new IllegalArgumentException("Truncated Socialbox file");
        }
    }

    /**
     * Reads a file held in memory, blobs included.
     *
     * @param bytes The file's bytes.
     * @param key What unlocks it, may be null for a file in the clear.
     * @return The file.
     * @throws IllegalArgumentException If it is malformed.
     * @throws CryptographyException If the key is wrong.
     * @throws VerificationException If the file was changed.
     */
    public static SocialboxFileFormat fromBytes(byte[] bytes, FileKey key)
    {
        try(Reader reader = new Reader(new MemoryChannel(bytes), key))
        {
            return reader.toFile();
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Reads a file held in memory with a password.
     *
     * @param bytes The file's bytes.
     * @param password The password, may be null for a file in the clear.
     * @return The file.
     */
    public static SocialboxFileFormat fromBytes(byte[] bytes, String password)
    {
        return fromBytes(bytes, password == null ? null : FileKey.password(password));
    }

    /**
     * Loads a whole file from disk, blobs included (for small files; {@link #open} streams large ones).
     *
     * @param path The path.
     * @param key What unlocks it, may be null.
     * @return The file.
     * @throws IOException If reading fails.
     */
    public static SocialboxFileFormat load(Path path, FileKey key) throws IOException
    {
        try(Reader reader = open(path, key))
        {
            return reader.toFile();
        }
    }

    /**
     * Opens a file on disk for reading, its header and object at once, its blobs as streams.
     *
     * @param path The path.
     * @param key What unlocks it, may be null.
     * @return The reader; close it when done.
     * @throws IOException If reading fails.
     */
    public static Reader open(Path path, FileKey key) throws IOException
    {
        FileChannel channel = FileChannel.open(path, StandardOpenOption.READ);
        try
        {
            return new Reader(channel, key);
        }
        catch(RuntimeException | IOException e)
        {
            channel.close();
            throw e;
        }
    }

    /**
     * An open single-object file, the header and object are read when it opens; blobs are read only when asked for.
     */
    public static final class Reader implements Closeable
    {
        private final SeekableByteChannel channel;
        private final FileFormat.Header header;
        private final byte[] fileKey;
        private final byte[] object;
        private final Map<String, Blobs.Info> blobs;

        private Reader(SeekableByteChannel channel, FileKey key) throws IOException
        {
            this.channel = channel;
            try
            {
                this.header = FileFormat.readHeader(channel);
                if(this.header.isArchive())
                {
                    throw new IllegalArgumentException("An archive is read with ArchiveSet");
                }

                this.fileKey = this.header.isEncrypted() ? FileFormat.unlock(this.header, key) : null;
                long end = channel.size() - this.header.length();
                long offset = 0;
                long sections = 0;
                byte[] object = null;
                Map<String, Blobs.Info> blobs = new LinkedHashMap<>();
                while(true)
                {
                    FileFormat.Frame frame = FileFormat.readFrame(channel, this.header, offset, end);
                    if(frame.tag() == FileFormat.TAG_END)
                    {
                        byte[] stored = FileFormat.readPayload(channel, this.header, frame, 1024);
                        byte[] plain = this.fileKey == null ? stored : this.open(FileFormat.TAG_END, frame.offset(), stored);
                        Map<?, ?> closing = Codec.decode(Encoding.MSGPACK, plain, Map.class);
                        if(closing == null || !(closing.get("sections") instanceof Number count) || count.longValue() != sections)
                        {
                            throw new VerificationException(VerificationException.Reason.INTEGRITY, "Sections of the file are missing");
                        }

                        break;
                    }

                    if(frame.tag() == FileFormat.TAG_OBJECT)
                    {
                        if(object != null || frame.offset() != 0)
                        {
                            throw new IllegalArgumentException("A Socialbox file holds one object, first");
                        }

                        byte[] stored = FileFormat.readPayload(channel, this.header, frame, MAX_OBJECT);
                        object = this.fileKey == null ? stored : this.open(FileFormat.TAG_OBJECT, frame.offset(), stored);
                    }
                    else if(frame.tag() == FileFormat.TAG_BLOB)
                    {
                        Blobs.Info blob = Blobs.read(channel, this.header, this.fileKey, frame);
                        if(blobs.putIfAbsent(blob.name(), blob) != null)
                        {
                            throw new IllegalArgumentException("Two blobs are named " + blob.name());
                        }
                    }

                    // Sections of types this reader does not know are skipped, and still counted
                    sections++;
                    offset = frame.end();
                }

                if(object == null)
                {
                    throw new IllegalArgumentException("The Socialbox file has no object");
                }

                this.object = object;
                this.blobs = Collections.unmodifiableMap(blobs);
            }
            catch(EOFException e)
            {
                throw new IllegalArgumentException("Truncated Socialbox file");
            }
        }

        private byte[] open(int tag, long offset, byte[] stored)
        {
            try
            {
                return FileFormat.open(this.fileKey, this.header, tag, offset, stored);
            }
            catch(CryptographyException e)
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, "The file was changed", e);
            }
        }

        /**
         * Returns the header.
         *
         * @return The header.
         */
        public FileFormat.Header getHeader()
        {
            return this.header;
        }

        /**
         * Returns the object's bytes.
         *
         * @return The MessagePack bytes.
         */
        public byte[] getObject()
        {
            return this.object.clone();
        }

        /**
         * Decodes the object.
         *
         * @param type The type.
         * @param <T> The type.
         * @return The object.
         */
        public <T> T object(Class<T> type)
        {
            return Codec.decode(Encoding.MSGPACK, this.object, type);
        }

        /**
         * Returns the blobs, by name.
         *
         * @return The blobs.
         */
        public Map<String, Blobs.Info> getBlobs()
        {
            return this.blobs;
        }

        /**
         * Opens a blob as a stream, checked chunk by chunk and as a whole at its end.
         *
         * @param name The blob's name.
         * @return The stream.
         * @throws IllegalArgumentException If there is no such blob.
         */
        public InputStream openBlob(String name)
        {
            Blobs.Info info = this.blobs.get(name);
            if(info == null)
            {
                throw new IllegalArgumentException("No blob named " + name);
            }

            return Blobs.open(this.channel, this.header, this.fileKey, info);
        }

        /**
         * Reads the whole file into memory.
         *
         * @return The file.
         */
        public SocialboxFileFormat toFile()
        {
            Map<String, Blob> loaded = new LinkedHashMap<>();
            this.blobs.forEach((name, info) -> loaded.put(name, new Blob(info.contentType(), Blobs.readAll(this.channel, this.header, this.fileKey, info))));
            return new SocialboxFileFormat(this.header.mime(), this.header.properties(), this.object, loaded);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException
        {
            this.channel.close();
        }
    }
}
