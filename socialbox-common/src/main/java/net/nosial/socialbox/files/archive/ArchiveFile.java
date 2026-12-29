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

package net.nosial.socialbox.files.archive;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.files.Blobs;
import net.nosial.socialbox.files.FileFormat;
import net.nosial.socialbox.interfaces.FileKey;
import net.nosial.socialbox.files.SocialboxFileFormat;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.zip.CRC32C;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

public final class ArchiveFile implements Closeable
{
    public static final int HEADER_SIZE = 4096;
    private static final int FOOTER_MAGIC = 0x53425846;
    private static final int FOOTER_PAYLOAD = 40;
    private static final int FOOTER_SECTION = FileFormat.FRAME + FOOTER_PAYLOAD;
    private static final long MAX_SECTION = 512L * 1024 * 1024;
    private static final int CACHE_BLOCKS = 16;

    private final Path path;
    private final FileChannel channel;
    private final FileFormat.Header header;
    private final byte[] fileKey;
    private final boolean writable;
    private final UUID archiveUuid;
    private final int part;
    private final long firstSeq;
    private final String type;
    private final Map<String, Object> properties;
    private final boolean compress;
    private final int blockSize;
    private final int checkpointEvery;
    private final ArchiveIndex index;
    private final Map<Long, List<ArchiveRecord>> cache;
    private final List<ArchiveIndex.Block> sinceCheckpoint;

    private volatile List<ArchiveRecord> pending;
    private int pendingBytes;
    private long dataEnd;
    private boolean footerPresent;
    private long lastCheckpoint;
    private volatile long nextSeq;
    private volatile long records;
    private volatile boolean damaged;
    private volatile String damage;

    /**
     * Creates an archive file instance backed by the supplied path, channel, header, encryption key, and descriptor metadata.
     * Initializes archive identity, part information, sequence state, archive type, immutable descriptor properties,
     * compression settings, block sizing, checkpoint configuration, index state, record cache, and pending checkpoint state.
     *
     * @param path the file system path associated with the archive file
     * @param channel the file channel used to access the archive contents
     * @param header the parsed archive file header containing format and property information
     * @param fileKey the key material used for archive file encryption or authentication
     * @param writable whether the archive file should allow write operations
     * @param descriptor the archive descriptor containing archive UUID, part number, first sequence number, type, and properties
     * @param checkpointEvery the number of records or operations between checkpoints
     */
    private ArchiveFile(Path path, FileChannel channel, FileFormat.Header header, byte[] fileKey, boolean writable, Map<?, ?> descriptor, int checkpointEvery)
    {
        this.path = path;
        this.channel = channel;
        this.header = header;
        this.fileKey = fileKey;
        this.writable = writable;
        this.archiveUuid = UUID.fromString(String.valueOf(descriptor.get("archive_uuid")));
        this.part = (int) ArchiveIndex.number(descriptor.get("part"));
        this.firstSeq = ArchiveIndex.number(descriptor.get("first_seq"));
        this.type = descriptor.get("type") instanceof String text ? text : "";
        Map<String, Object> properties = new LinkedHashMap<>();
        if(descriptor.get("properties") instanceof Map<?, ?> map)
        {
            map.forEach((key, value) -> properties.put(String.valueOf(key), value));
        }

        this.properties = Map.copyOf(properties);
        this.compress = "zlib".equals(header.properties().get("compression"));
        this.blockSize = header.properties().get("block_size") instanceof Number size ? (int) Math.clamp(size.longValue(), 4096, 64L * 1024 * 1024) : ArchiveOptions.DEFAULT_BLOCK_SIZE;
        this.checkpointEvery = checkpointEvery;
        this.index = new ArchiveIndex();
        this.cache = Collections.synchronizedMap(new LinkedHashMap<>(32, 0.75f, true)
        {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, List<ArchiveRecord>> eldest)
            {
                return this.size() > CACHE_BLOCKS;
            }
        });
        this.sinceCheckpoint = new ArrayList<>();
        this.pending = List.of();
        this.lastCheckpoint = -1;
        this.nextSeq = this.firstSeq;
    }

    // Creating and opening

    /**
     * Creates a new part.
     *
     * @param path The file; it must not exist.
     * @param options The archive's options.
     * @param part The part's number, from 1.
     * @param firstSeq The sequence number its first record gets.
     * @return The part, open for writing.
     * @throws IOException If it cannot be written.
     */
    public static ArchiveFile create(Path path, ArchiveOptions options, int part, long firstSeq) throws IOException
    {
        Map<String, Object> cleartext = new LinkedHashMap<>();
        cleartext.put("archive_uuid", options.archiveUuid().toString());
        cleartext.put("part", part);
        cleartext.put("first_seq", firstSeq);
        cleartext.put("compression", options.compress() ? "zlib" : "none");
        cleartext.put("block_size", options.blockSize());
        cleartext.put("created", System.currentTimeMillis());
        byte[] fileKey = null;
        int flags = FileFormat.FLAG_ARCHIVE;
        if(!options.locks().isEmpty())
        {
            fileKey = Cryptography.randomBytes(Cryptography.KEY_LENGTH);
            cleartext.put("protection", FileFormat.protect(fileKey, SocialboxFileFormat.ARCHIVE, options.locks()));
            flags |= FileFormat.FLAG_ENCRYPTED;
        }

        FileFormat.Header header = null;
        for(int size = HEADER_SIZE; header == null; size *= 2)
        {
            try
            {
                header = FileFormat.header(flags, SocialboxFileFormat.ARCHIVE, cleartext, size);
            }
            catch(IllegalArgumentException e)
            {
                if(size > 1024 * 1024)
                {
                    throw e;
                }
            }
        }

        // What the archive is about is sealed in its description; the clear header only says how to read it
        Map<String, Object> descriptor = new LinkedHashMap<>();
        descriptor.put("archive_uuid", options.archiveUuid().toString());
        descriptor.put("part", part);
        descriptor.put("first_seq", firstSeq);
        descriptor.put("type", options.type());
        descriptor.put("properties", options.properties());
        byte[] described = Codec.encode(Encoding.MSGPACK, descriptor);
        byte[] object = fileKey == null ? described : FileFormat.seal(fileKey, header, FileFormat.TAG_OBJECT, 0, described);

        Files.createDirectories(path.toAbsolutePath().getParent());
        FileChannel channel = FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.READ, StandardOpenOption.WRITE);
        try
        {
            FileFormat.writeFully(channel, 0, header.bytes());
            FileFormat.writeFully(channel, header.length(), FileFormat.frame(FileFormat.TAG_OBJECT, object.length));
            FileFormat.writeFully(channel, header.length() + FileFormat.FRAME, object);
            ArchiveFile file = new ArchiveFile(path, channel, header, fileKey, true, descriptor, options.checkpointEvery());
            file.dataEnd = FileFormat.FRAME + object.length;
            file.writeFooter();
            channel.force(true);
            return file;
        }
        catch(IOException | RuntimeException e)
        {
            channel.close();
            Files.deleteIfExists(path);
            throw e;
        }
    }

    /**
     * Opens a part.
     *
     * @param path The file.
     * @param keys Gives the key of a part from its header (each part may be locked under another key); may return null for a part in the clear.
     * @param writable Whether to append to it.
     * @param checkpointEvery After how many blocks to write a checkpoint when appending.
     * @return The part.
     * @throws IOException If it cannot be read.
     * @throws IllegalArgumentException If it is not an archive.
     * @throws CryptographyException If the key does not open it.
     */
    public static ArchiveFile open(Path path, Function<FileFormat.Header, FileKey> keys, boolean writable, int checkpointEvery) throws IOException
    {
        FileChannel channel = writable ? FileChannel.open(path, StandardOpenOption.READ, StandardOpenOption.WRITE) : FileChannel.open(path, StandardOpenOption.READ);
        try
        {
            FileFormat.Header header = FileFormat.readHeader(channel);
            if(!header.isArchive() || !SocialboxFileFormat.ARCHIVE.equals(header.mime()))
            {
                throw new IllegalArgumentException(path + " is not a Socialbox archive");
            }

            byte[] fileKey = header.isEncrypted() ? FileFormat.unlock(header, keys == null ? null : keys.apply(header)) : null;
            long sectionsEnd = channel.size() - header.length();
            FileFormat.Frame object = FileFormat.readFrame(channel, header, 0, sectionsEnd);
            if(object.tag() != FileFormat.TAG_OBJECT)
            {
                throw new IllegalArgumentException(path + " has no archive description");
            }

            byte[] stored = FileFormat.readPayload(channel, header, object, 64 * 1024);
            Map<?, ?> descriptor = Codec.decode(Encoding.MSGPACK, fileKey == null ? stored : unseal(fileKey, header, FileFormat.TAG_OBJECT, 0, stored), Map.class);
            if(descriptor == null || !String.valueOf(descriptor.get("archive_uuid")).equals(String.valueOf(header.properties().get("archive_uuid"))) ||
                    ArchiveIndex.number(descriptor.get("part")) != ArchiveIndex.number(header.properties().get("part")) ||
                    ArchiveIndex.number(descriptor.get("first_seq")) != ArchiveIndex.number(header.properties().get("first_seq")))
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, path + ": the header does not match the archive's sealed description");
            }

            ArchiveFile file = new ArchiveFile(path, channel, header, fileKey, writable, descriptor, checkpointEvery);
            file.load(object.end(), sectionsEnd);
            return file;
        }
        catch(EOFException e)
        {
            channel.close();
            throw new IllegalArgumentException(path + " is truncated");
        }
        catch(IOException | RuntimeException e)
        {
            channel.close();
            throw e;
        }
    }

    /**
     * Reads the index: through the footer and checkpoints when they are sound, otherwise by recovering.
     */
    private void load(long objectEnd, long sectionsEnd) throws IOException
    {
        Footer footer = this.readFooter(objectEnd, sectionsEnd);
        long scanFrom = objectEnd;
        if(footer != null)
        {
            this.dataEnd = footer.dataEnd();
            this.footerPresent = true;
            if(footer.checkpoint() >= 0)
            {
                scanFrom = this.loadCheckpoints(footer.checkpoint());
            }

            this.nextSeq = Math.max(this.nextSeq, footer.nextSeq());
            this.records = footer.records();
            this.scan(scanFrom, this.dataEnd, false);
            return;
        }

        long position = objectEnd;
        long newestCheckpoint = -1;
        long tail = sectionsEnd;
        while(position < sectionsEnd)
        {
            FileFormat.Frame frame;
            try
            {
                frame = FileFormat.readFrame(this.channel, this.header, position, sectionsEnd);
            }
            catch(IllegalArgumentException e)
            {
                tail = position;
                break;
            }

            if(frame.tag() == FileFormat.TAG_CHECKPOINT)
            {
                newestCheckpoint = frame.offset();
            }
            else if(frame.tag() == FileFormat.TAG_FOOTER)
            {
                // An older footer that a later write had not yet removed is harmless
                tail = position;
                break;
            }

            position = frame.end();
        }

        this.dataEnd = tail;
        long indexed = objectEnd;
        if(newestCheckpoint >= 0)
        {
            try
            {
                indexed = this.loadCheckpoints(newestCheckpoint);
            }
            catch(VerificationException | IllegalArgumentException e)
            {
                indexed = objectEnd;
                this.resetIndex();
            }
        }

        this.dataEnd = this.scan(indexed, tail, true);
        this.records = this.countRecords();
        if(this.writable && !this.damaged)
        {
            this.channel.truncate(this.header.length() + this.dataEnd);
            this.writeFooter();
            this.channel.force(true);
        }
    }

    /**
     * Resets the indexing state to the beginning of the configured sequence range.
     * <p>
     * Clears any checkpoint tracking accumulated during indexing, marks that no
     * checkpoint has been processed, and positions the next sequence to the first
     * sequence so scanning can start over from the initial state.
     */
    private void resetIndex()
    {
        // Checkpoints that do not open are ignored; the blocks are scanned instead
        this.sinceCheckpoint.clear();
        this.lastCheckpoint = -1;
        this.nextSeq = this.firstSeq;
    }

    /**
     * Counts the total number of records across all entries in the current archive index snapshot.
     *
     * @return the total number of records in the snapshot
     */
    private long countRecords()
    {
        long count = 0;
        ArchiveIndex.Snapshot snapshot = this.index.snapshot();
        for(int i = 0; i < snapshot.size(); i++)
        {
            count += snapshot.get(i).count();
        }

        return count;
    }

    /**
     * Follows the checkpoint chain from the newest and indexes every block it names, oldest first.
     *
     * @return The offset just past what the newest checkpoint covers.
     */
    private long loadCheckpoints(long newest) throws IOException
    {
        List<Map<?, ?>> chain = new ArrayList<>();
        long position = newest;
        Set<Long> seen = new HashSet<>();
        while(position >= 0)
        {
            if(!seen.add(position))
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, this.path + ": the checkpoints loop");
            }

            FileFormat.Frame frame = FileFormat.readFrame(this.channel, this.header, position, this.dataEnd);
            if(frame.tag() != FileFormat.TAG_CHECKPOINT)
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, this.path + ": a checkpoint is missing");
            }

            byte[] stored = FileFormat.readPayload(this.channel, this.header, frame, MAX_SECTION);
            Map<?, ?> checkpoint = Codec.decode(Encoding.MSGPACK, this.fileKey == null ? stored :
                    unseal(this.fileKey, this.header, FileFormat.TAG_CHECKPOINT, frame.offset(), stored), Map.class);
            if(checkpoint == null)
            {
                throw new IllegalArgumentException("Malformed archive checkpoint");
            }

            chain.add(checkpoint);
            long previous = ArchiveIndex.number(checkpoint.get("previous"));
            if(previous >= position)
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, this.path + ": the checkpoints are out of order");
            }

            position = previous;
        }

        Collections.reverse(chain);
        long end = 0;
        long prefix = Long.MIN_VALUE;
        for(Map<?, ?> checkpoint : chain)
        {
            if(checkpoint.get("blocks") instanceof List<?> blocks)
            {
                for(Object entry : blocks)
                {
                    if(entry instanceof Map<?, ?> map)
                    {
                        ArchiveIndex.Block block = this.index.add(ArchiveIndex.Block.decode(map, prefix));
                        prefix = block.prefixMaxTime();
                        this.nextSeq = Math.max(this.nextSeq, block.maxSeq() + 1);
                    }
                }
            }

            end = ArchiveIndex.number(checkpoint.get("end"));
            this.nextSeq = Math.max(this.nextSeq, ArchiveIndex.number(checkpoint.get("next_seq")));
        }

        this.lastCheckpoint = newest;
        return end;
    }

    /**
     * Indexes the blocks between two offsets by reading them.
     *
     * @param recovering Whether this is a recovery (a bad last section is then a torn write).
     * @return Where the sound data ends.
     */
    private long scan(long from, long to, boolean recovering) throws IOException
    {
        long position = from;
        while(position < to)
        {
            FileFormat.Frame frame;
            try
            {
                frame = FileFormat.readFrame(this.channel, this.header, position, to);
            }
            catch(IllegalArgumentException e)
            {
                if(recovering)
                {
                    return position;
                }

                throw new VerificationException(VerificationException.Reason.INTEGRITY, this.path + ": a section is cut short", e);
            }

            if(frame.tag() == FileFormat.TAG_BLOCK)
            {
                List<ArchiveRecord> block;
                try
                {
                    block = this.decodeBlock(frame);
                }
                catch(VerificationException | IllegalArgumentException e)
                {
                    if(recovering && frame.end() == to)
                    {
                        // The last section was being written when the part was interrupted
                        return position;
                    }

                    this.damaged = true;
                    this.damage = this.path + ": the block at " + frame.offset() + " is damaged (" + e.getMessage() + ")";
                    return position;
                }

                ArchiveIndex.Block entry = this.index.add(entry(frame, block));
                this.sinceCheckpoint.add(entry);
                this.nextSeq = Math.max(this.nextSeq, entry.maxSeq() + 1);
            }

            position = frame.end();
        }

        return position;
    }

    /**
     * Appends a record; it is written with its block once the block fills or the part is flushed.
     *
     * @param record The record.
     * @return Its sequence number.
     * @throws IOException If a full block cannot be written.
     */
    public synchronized long append(ArchiveRecord record) throws IOException
    {
        this.requireWritable();
        long seq = this.nextSeq;
        ArchiveRecord numbered = record.withSeq(seq);
        List<ArchiveRecord> next = new ArrayList<>(this.pending.size() + 1);
        next.addAll(this.pending);
        next.add(numbered);
        this.pending = Collections.unmodifiableList(next);
        this.nextSeq = seq + 1;
        this.records++;
        this.pendingBytes += numbered.object().length + numbered.key().length() * 2 + numbered.type().length() + 48 + numbered.blobs().size() * 64;
        if(this.pendingBytes >= this.blockSize)
        {
            this.writeBlock();
        }

        return seq;
    }

    /**
     * Writes a blob into the part now, streaming it; a record that refers to it is appended next.
     *
     * @param source The blob.
     * @return Where it is.
     * @throws IOException If writing or reading the source fails.
     */
    public synchronized BlobReference appendBlob(Blobs.Source source) throws IOException
    {
        this.requireWritable();
        this.removeFooter();
        this.channel.position(this.header.length() + this.dataEnd);
        FileFormat.Frame frame = Blobs.write(this.channel, this.header, this.fileKey, this.dataEnd, source);
        this.dataEnd = frame.end();
        return new BlobReference(source.name(), source.contentType(), source.size(), this.part, frame.offset());
    }

    /**
     * Opens a blob of this part as a stream, checked as it is read.
     *
     * @param blob The blob.
     * @return The stream.
     * @throws IOException If it cannot be read.
     */
    public InputStream openBlob(BlobReference blob) throws IOException
    {
        if(blob.part() != this.part)
        {
            throw new IllegalArgumentException("The blob is in part " + blob.part());
        }

        FileFormat.Frame frame = FileFormat.readFrame(this.channel, this.header, blob.offset(), this.channel.size() - this.header.length());
        if(frame.tag() != FileFormat.TAG_BLOB)
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, "No blob at " + blob.offset());
        }

        Blobs.Info info = Blobs.read(this.channel, this.header, this.fileKey, frame);
        if(!info.name().equals(blob.name()) || info.size() != blob.size())
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, "The blob at " + blob.offset() + " is not " + blob.name());
        }

        return Blobs.open(this.channel, this.header, this.fileKey, info);
    }

    /**
     * Writes what is buffered as a block and syncs it, then writes the footer (and a checkpoint when enough blocks
     * were written since the last one) and syncs again. After it returns, every record appended so far survives a
     * crash.
     *
     * @throws IOException If writing fails.
     */
    public synchronized void flush() throws IOException
    {
        if(!this.writable || this.damaged)
        {
            return;
        }

        this.writeBlock();
        if(this.sinceCheckpoint.size() >= this.checkpointEvery)
        {
            this.writeCheckpoint();
        }

        if(!this.footerPresent)
        {
            this.channel.force(false);
            this.writeFooter();
            this.channel.force(false);
        }
    }

    /**
     * Returns whether records wait to be written.
     *
     * @return True if a flush would write something.
     */
    public synchronized boolean isDirty()
    {
        return !this.pending.isEmpty() || (this.writable && !this.footerPresent);
    }

    private void writeBlock() throws IOException
    {
        List<ArchiveRecord> records = this.pending;
        if(records.isEmpty())
        {
            return;
        }

        this.removeFooter();
        List<Map<String, Object>> encoded = new ArrayList<>(records.size());
        records.forEach(record -> encoded.add(encode(record)));
        byte[] plain = Codec.encode(Encoding.MSGPACK, encoded);
        byte[] packed = this.compress ? deflate(plain) : plain;
        long offset = this.dataEnd;
        byte[] payload = this.fileKey == null ? packed : FileFormat.seal(this.fileKey, this.header, FileFormat.TAG_BLOCK, offset, packed);
        FileFormat.writeFully(this.channel, this.header.length() + offset, FileFormat.frame(FileFormat.TAG_BLOCK, payload.length));
        FileFormat.writeFully(this.channel, this.header.length() + offset + FileFormat.FRAME, payload);
        FileFormat.Frame frame = new FileFormat.Frame(FileFormat.TAG_BLOCK, offset, payload.length);
        ArchiveIndex.Block block = this.index.add(entry(frame, records));
        this.cache.put(offset, records);
        this.sinceCheckpoint.add(block);
        this.dataEnd = frame.end();
        this.pending = List.of();
        this.pendingBytes = 0;
    }

    /**
     * Writes a checkpoint frame for entries recorded since the previous checkpoint.
     * <p>
     * If there are no entries pending checkpointing, this method returns without
     * modifying the archive. Otherwise, it removes the current footer, serializes
     * checkpoint metadata, optionally encrypts and authenticates the checkpoint
     * payload, writes the checkpoint frame and payload at the current data end, and
     * updates checkpoint state.
     *
     * @throws IOException if the checkpoint frame or payload cannot be written
     */
    private void writeCheckpoint() throws IOException
    {
        if(this.sinceCheckpoint.isEmpty())
        {
            return;
        }

        this.removeFooter();
        long offset = this.dataEnd;
        byte[] plain = Codec.encode(Encoding.MSGPACK, ArchiveIndex.checkpoint(this.lastCheckpoint, offset, this.nextSeq, this.sinceCheckpoint));
        byte[] payload = this.fileKey == null ? plain : FileFormat.seal(this.fileKey, this.header, FileFormat.TAG_CHECKPOINT, offset, plain);
        FileFormat.writeFully(this.channel, this.header.length() + offset, FileFormat.frame(FileFormat.TAG_CHECKPOINT, payload.length));
        FileFormat.writeFully(this.channel, this.header.length() + offset + FileFormat.FRAME, payload);
        this.lastCheckpoint = offset;
        this.dataEnd = offset + FileFormat.FRAME + payload.length;
        this.sinceCheckpoint.clear();
    }

    /**
     * Writes the file footer at the end of the current data region.
     * <p>
     * The footer payload contains the footer magic value, last checkpoint offset, data end
     * offset, next sequence number, record count, and a CRC32C checksum over the footer
     * fields excluding the checksum itself. The footer is written as a framed footer record
     * after the header and data section, and the footer state is marked as present after the
     * write completes.
     *
     * @throws IOException if the footer frame or payload cannot be written to the underlying channel
     */
    private void writeFooter() throws IOException
    {
        ByteBuffer payload = ByteBuffer.allocate(FOOTER_PAYLOAD);
        payload.putInt(FOOTER_MAGIC).putLong(this.lastCheckpoint).putLong(this.dataEnd).putLong(this.nextSeq).putLong(this.records);
        CRC32C crc = new CRC32C();
        crc.update(payload.array(), 0, FOOTER_PAYLOAD - 4);
        payload.putInt((int) crc.getValue());
        FileFormat.writeFully(this.channel, this.header.length() + this.dataEnd, FileFormat.frame(FileFormat.TAG_FOOTER, FOOTER_PAYLOAD));
        FileFormat.writeFully(this.channel, this.header.length() + this.dataEnd + FileFormat.FRAME, payload.array());
        this.footerPresent = true;
    }

    /**
     * Removes the footer from the underlying channel if one is currently present.
     * <p>
     * The channel is truncated to the end of the data section, immediately after
     * the header and data content, and the footer-present state is cleared.
     *
     * @throws IOException if the channel cannot be truncated
     */
    private void removeFooter() throws IOException
    {
        if(this.footerPresent)
        {
            this.channel.truncate(this.header.length() + this.dataEnd);
            this.footerPresent = false;
        }
    }

    /**
     * Ensures that this instance is in a state that permits write operations.
     *
     * @throws IllegalStateException if this instance is open for reading or is in a damaged state
     */
    private void requireWritable()
    {
        if(!this.writable)
        {
            throw new IllegalStateException(this.path + " is open for reading");
        }

        if(this.damaged)
        {
            throw new IllegalStateException(this.damage);
        }
    }

    /**
     * Describes footer metadata for a persisted data segment, including checkpoint
     * information, data boundary position, next sequence value, and record count.
     */
    private record Footer(long checkpoint, long dataEnd, long nextSeq, long records)
    {
    }

    /**
     * Reads and validates the footer section located at the end of the sections area.
     *
     * @param objectEnd the minimum valid offset for section data
     * @param sectionsEnd the offset marking the end of the sections area
     * @return the parsed footer if present and valid, or null if no valid footer is found
     * @throws IOException if the footer bytes cannot be read from the channel
     */
    private Footer readFooter(long objectEnd, long sectionsEnd) throws IOException
    {
        long at = sectionsEnd - FOOTER_SECTION;
        if(at < objectEnd)
        {
            return null;
        }

        ByteBuffer bytes = FileFormat.readFully(this.channel, this.header.length() + at, FOOTER_SECTION);
        if((bytes.get() & 0xFF) != FileFormat.TAG_FOOTER || bytes.getLong() != FOOTER_PAYLOAD)
        {
            return null;
        }

        byte[] payload = new byte[FOOTER_PAYLOAD];
        bytes.get(payload);
        CRC32C crc = new CRC32C();
        crc.update(payload, 0, FOOTER_PAYLOAD - 4);
        ByteBuffer fields = ByteBuffer.wrap(payload);
        if(fields.getInt() != FOOTER_MAGIC)
        {
            return null;
        }

        long checkpoint = fields.getLong();
        long dataEnd = fields.getLong();
        long nextSeq = fields.getLong();
        long records = fields.getLong();
        if(fields.getInt() != (int) crc.getValue() || dataEnd != at || checkpoint >= dataEnd)
        {
            return null;
        }

        return new Footer(checkpoint, dataEnd, nextSeq, records);
    }

    /**
     * Returns the newest record of a key in this part.
     *
     * @param key The key.
     * @return The record, or null.
     */
    public ArchiveRecord get(String key)
    {
        List<ArchiveRecord> pending = this.pending;
        for(int i = pending.size() - 1; i >= 0; i--)
        {
            if(pending.get(i).key().equals(key))
            {
                return pending.get(i);
            }
        }

        ArchiveIndex.Snapshot snapshot = this.index.snapshot();
        for(int i = snapshot.size() - 1; i >= 0; i--)
        {
            ArchiveIndex.Block block = snapshot.get(i);
            if(!block.mayContain(key))
            {
                continue;
            }

            ArchiveRecord newest = null;
            for(ArchiveRecord record : this.readBlock(block))
            {
                if(record.key().equals(key) && (newest == null || record.seq() > newest.seq()))
                {
                    newest = record;
                }
            }

            if(newest != null)
            {
                return newest;
            }
        }

        return null;
    }

    /**
     * Iterates over every record in order, versions and deletions included; blocks are read one at a time.
     *
     * @return The records.
     */
    public Iterable<ArchiveRecord> scan()
    {
        return this.records(block -> true, record -> true);
    }

    /**
     * Iterates over the records whose sequence numbers are in a range.
     *
     * @param fromSeq The smallest.
     * @param toSeq The largest.
     * @return The records.
     */
    public Iterable<ArchiveRecord> range(long fromSeq, long toSeq)
    {
        return this.records(block -> block.maxSeq() >= fromSeq && block.minSeq() <= toSeq, record -> record.seq() >= fromSeq && record.seq() <= toSeq);
    }

    /**
     * Iterates over the records whose times are in a range; only blocks that may hold such records are read.
     *
     * @param from The earliest time.
     * @param to The latest time.
     * @return The records.
     */
    public Iterable<ArchiveRecord> between(long from, long to)
    {
        return this.records(block -> block.maxTime() >= from && block.minTime() <= to, record -> record.time() >= from && record.time() <= to);
    }

    /**
     * Returns the records not yet written in a block, newest last.
     *
     * @return The records.
     */
    List<ArchiveRecord> pendingRecords()
    {
        return this.pending;
    }

    /**
     * Returns the index as it is now.
     *
     * @return The snapshot.
     */
    ArchiveIndex.Snapshot indexSnapshot()
    {
        return this.index.snapshot();
    }

    /**
     * Reads a block's records, from the cache when it was read lately.
     *
     * @param block The block.
     * @return Its records.
     */
    List<ArchiveRecord> readBlock(ArchiveIndex.Block block)
    {
        List<ArchiveRecord> cached = this.cache.get(block.offset());
        if(cached != null)
        {
            return cached;
        }

        try
        {
            FileFormat.Frame frame = new FileFormat.Frame(FileFormat.TAG_BLOCK, block.offset(), block.length());
            List<ArchiveRecord> records = this.decodeBlock(frame);
            this.cache.put(block.offset(), records);
            return records;
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private Iterable<ArchiveRecord> records(Predicate<ArchiveIndex.Block> blocks, Predicate<ArchiveRecord> keep)
    {
        List<ArchiveRecord> unwritten = this.pending;
        ArchiveIndex.Snapshot snapshot = this.index.snapshot();
        List<ArchiveRecord> pending = !unwritten.isEmpty() && snapshot.size() > 0 &&
                snapshot.get(snapshot.size() - 1).maxSeq() >= unwritten.getFirst().seq() ? List.of() : unwritten;
        return () -> new Iterator<>()
        {
            private int next;
            private Iterator<ArchiveRecord> current = Collections.emptyIterator();
            private boolean pendingDone;
            private ArchiveRecord ahead;

            @Override
            public boolean hasNext()
            {
                while(this.ahead == null)
                {
                    if(this.current.hasNext())
                    {
                        ArchiveRecord record = this.current.next();
                        if(keep.test(record))
                        {
                            this.ahead = record;
                        }

                        continue;
                    }

                    if(this.next < snapshot.size())
                    {
                        ArchiveIndex.Block block = snapshot.get(this.next++);
                        if(blocks.test(block))
                        {
                            this.current = ArchiveFile.this.readBlock(block).iterator();
                        }

                        continue;
                    }

                    if(!this.pendingDone)
                    {
                        this.pendingDone = true;
                        this.current = pending.iterator();
                        continue;
                    }

                    return false;
                }

                return true;
            }

            @Override
            public ArchiveRecord next()
            {
                if(!this.hasNext())
                {
                    throw new NoSuchElementException();
                }

                ArchiveRecord record = this.ahead;
                this.ahead = null;
                return record;
            }
        };
    }

    /**
     * Decodes the archive records contained in the specified frame.
     *
     * @param frame the frame identifying the archive block payload to read and decode
     * @return an unmodifiable list of decoded archive records
     * @throws IOException if the block payload cannot be read from the underlying channel
     * @throws IllegalArgumentException if the block payload or any archive record is malformed
     */
    private List<ArchiveRecord> decodeBlock(FileFormat.Frame frame) throws IOException
    {
        byte[] stored = FileFormat.readPayload(this.channel, this.header, frame, MAX_SECTION);
        byte[] packed = this.fileKey == null ? stored : unseal(this.fileKey, this.header, FileFormat.TAG_BLOCK, frame.offset(), stored);
        byte[] plain = this.compress ? inflate(packed) : packed;
        List<?> encoded = Codec.decode(Encoding.MSGPACK, plain, List.class);
        if(encoded == null)
        {
            throw new IllegalArgumentException("Malformed archive block");
        }

        List<ArchiveRecord> records = new ArrayList<>(encoded.size());
        for(Object entry : encoded)
        {
            if(!(entry instanceof Map<?, ?> map))
            {
                throw new IllegalArgumentException("Malformed archive record");
            }

            records.add(decode(map));
        }

        return Collections.unmodifiableList(records);
    }

    /**
     * Creates an archive index block for the supplied frame and records.
     * <p>
     * The generated block contains the frame location, record count, minimum and maximum
     * sequence values, minimum and maximum timestamps, minimum and maximum keys, and a
     * bloom filter built from the record keys.
     *
     * @param frame the frame that provides the block offset and length
     * @param records the archive records used to compute index metadata
     * @return an archive index block describing the supplied frame and records
     */
    private static ArchiveIndex.Block entry(FileFormat.Frame frame, List<ArchiveRecord> records)
    {
        long minSeq = Long.MAX_VALUE;
        long maxSeq = Long.MIN_VALUE;
        long minTime = Long.MAX_VALUE;
        long maxTime = Long.MIN_VALUE;
        String minKey = null;
        String maxKey = null;
        List<String> keys = new ArrayList<>(records.size());
        for(ArchiveRecord record : records)
        {
            minSeq = Math.min(minSeq, record.seq());
            maxSeq = Math.max(maxSeq, record.seq());
            minTime = Math.min(minTime, record.time());
            maxTime = Math.max(maxTime, record.time());
            minKey = minKey == null || record.key().compareTo(minKey) < 0 ? record.key() : minKey;
            maxKey = maxKey == null || record.key().compareTo(maxKey) > 0 ? record.key() : maxKey;
            keys.add(record.key());
        }

        return new ArchiveIndex.Block(frame.offset(), frame.length(), records.size(), minSeq, maxSeq, minTime, maxTime, minKey, maxKey,
                ArchiveIndex.bloom(keys), maxTime);
    }

    /**
     * Encodes the specified archive record into a map representation suitable for storage or serialization.
     * The returned map contains the record key, sequence, type, time, object payload, deletion marker when
     * applicable, and blob reference metadata when present.
     *
     * @param record the archive record to encode
     * @return a map containing the encoded archive record data
     */
    private static Map<String, Object> encode(ArchiveRecord record)
    {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("k", record.key());
        map.put("s", record.seq());
        map.put("y", record.type());
        map.put("t", record.time());
        if(record.deleted())
        {
            map.put("d", true);
        }

        map.put("o", record.object());
        if(!record.blobs().isEmpty())
        {
            List<Map<String, Object>> blobs = new ArrayList<>();
            for(BlobReference blob : record.blobs())
            {
                Map<String, Object> ref = new LinkedHashMap<>();
                ref.put("n", blob.name());
                ref.put("c", blob.contentType() == null ? "" : blob.contentType());
                ref.put("z", blob.size());
                ref.put("p", blob.part());
                ref.put("f", blob.offset());
                blobs.add(ref);
            }

            map.put("b", blobs);
        }

        return map;
    }

    /**
     * Decodes an archive record from the supplied map representation.
     *
     * @param map the map containing the encoded archive record values
     * @return the decoded archive record
     */
    private static ArchiveRecord decode(Map<?, ?> map)
    {
        List<BlobReference> blobs = new ArrayList<>();
        if(map.get("b") instanceof List<?> list)
        {
            for(Object entry : list)
            {
                if(entry instanceof Map<?, ?> ref)
                {
                    String type = ref.get("c") instanceof String text && !text.isEmpty() ? text : null;
                    blobs.add(new BlobReference(String.valueOf(ref.get("n")), type, ArchiveIndex.number(ref.get("z")), (int) ArchiveIndex.number(ref.get("p")),
                            ArchiveIndex.number(ref.get("f"))));
                }
            }
        }

        return new ArchiveRecord(String.valueOf(map.get("k")), ArchiveIndex.number(map.get("s")), map.get("y") instanceof String type ? type : "",
                ArchiveIndex.number(map.get("t")), Boolean.TRUE.equals(map.get("d")), map.get("o") instanceof byte[] object ? object : new byte[0], blobs);
    }

    /**
     * Unseals and verifies an encrypted archive section using the provided file key,
     * archive header, section tag, offset, and stored sealed data.
     *
     * @param fileKey the key used to open the sealed archive section
     * @param header the archive header containing format and cryptographic metadata
     * @param tag the identifier of the archive section being opened
     * @param offset the expected offset of the archive section
     * @param stored the sealed section data to open and verify
     * @return the unsealed section data
     * @throws VerificationException if the sealed data fails integrity verification
     */
    private static byte[] unseal(byte[] fileKey, FileFormat.Header header, int tag, long offset, byte[] stored)
    {
        try
        {
            return FileFormat.open(fileKey, header, tag, offset, stored);
        }
        catch(CryptographyException e)
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, "A section of the archive was changed or moved", e);
        }
    }

    /**
     * Rewrites the locks of this part's file key (after a key rotation, or to add a password) without moving anything
     * else: archive headers are padded so they are rewritten in place.
     *
     * @param locks The new locks.
     * @throws IOException If writing fails.
     */
    public synchronized void rewrap(List<FileKey> locks) throws IOException
    {
        this.requireWritable();
        if(this.fileKey == null || locks.isEmpty())
        {
            throw new IllegalStateException("Only an encrypted part is rewrapped, and never into the clear");
        }

        Map<String, Object> properties = new LinkedHashMap<>(this.header.properties());
        properties.put("protection", FileFormat.protect(this.fileKey, SocialboxFileFormat.ARCHIVE, locks));
        FileFormat.Header rewritten = FileFormat.encodeHeader(this.header.flags(), this.header.mime(), properties, this.header.length());
        FileFormat.writeFully(this.channel, 0, rewritten.bytes());
        this.channel.force(true);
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
     * Returns the next sequence number.
     *
     * @return The number.
     */
    public long getNextSeq()
    {
        return this.nextSeq;
    }

    /**
     * Returns the first sequence number of this part.
     *
     * @return The number.
     */
    public long getFirstSeq()
    {
        return this.firstSeq;
    }

    /**
     * Returns how many records the part holds.
     *
     * @return The count.
     */
    public long getRecords()
    {
        return this.records;
    }

    /**
     * Returns the part's size on disk.
     *
     * @return The bytes.
     */
    public synchronized long getSize()
    {
        return this.header.length() + this.dataEnd + (this.footerPresent ? FOOTER_SECTION : 0);
    }

    /**
     * Returns the file.
     *
     * @return The path.
     */
    public Path getPath()
    {
        return this.path;
    }

    /**
     * Returns the archive's identity.
     *
     * @return The UUID.
     */
    public UUID getArchiveUuid()
    {
        return this.archiveUuid;
    }

    /**
     * Returns the part's number.
     *
     * @return The number, from 1.
     */
    public int getPart()
    {
        return this.part;
    }

    /**
     * Returns what the archive holds, from its sealed description.
     *
     * @return The type.
     */
    public String getType()
    {
        return this.type;
    }

    /**
     * Returns the archive's own properties, from its sealed description.
     *
     * @return The properties.
     */
    public Map<String, Object> getProperties()
    {
        return this.properties;
    }

    /**
     * Returns whether a damaged section stopped the part from being read past it.
     *
     * @return True if damaged.
     */
    public boolean isDamaged()
    {
        return this.damaged;
    }

    /**
     * Returns what is damaged, if anything.
     *
     * @return The description, or null.
     */
    public String getDamage()
    {
        return this.damage;
    }

    /**
     * Writes what is buffered, a checkpoint of the blocks since the last one, and the footer, then closes the file.
     *
     * @throws IOException If writing fails.
     */
    @Override
    public synchronized void close() throws IOException
    {
        try
        {
            if(this.writable && !this.damaged && this.channel.isOpen())
            {
                this.writeBlock();
                this.writeCheckpoint();
                if(!this.footerPresent)
                {
                    this.channel.force(false);
                    this.writeFooter();
                }

                this.channel.force(false);
            }
        }
        finally
        {
            this.channel.close();
        }
    }

    /**
     * Returns whether a file is a Socialbox archive, from its header.
     *
     * @param path The file.
     * @return True for an archive.
     */
    public static boolean isArchive(Path path)
    {
        try
        {
            return Files.isRegularFile(path) && SocialboxFileFormat.peek(path).isArchive();
        }
        catch(IOException | RuntimeException e)
        {
            return false;
        }
    }

    // Helpers

    private static byte[] deflate(byte[] data)
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length / 2 + 64);
        try(Deflater deflater = new Deflater(Deflater.BEST_SPEED))
        {
            deflater.setInput(data);
            deflater.finish();
            byte[] buffer = new byte[64 * 1024];
            while(!deflater.finished())
            {
                out.write(buffer, 0, deflater.deflate(buffer));
            }
        }

        return out.toByteArray();
    }

    private static byte[] inflate(byte[] data)
    {
        Inflater inflater = new Inflater();
        inflater.setInput(data);
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length * 3);
        byte[] buffer = new byte[64 * 1024];
        try
        {
            while(!inflater.finished())
            {
                int count = inflater.inflate(buffer);
                if(count == 0 && (inflater.needsInput() || inflater.needsDictionary()))
                {
                    throw new IllegalArgumentException("Malformed archive block");
                }

                out.write(buffer, 0, count);
                if(out.size() > MAX_SECTION)
                {
                    throw new IllegalArgumentException("Malformed archive block");
                }
            }
        }
        catch(DataFormatException e)
        {
            throw new IllegalArgumentException("Malformed archive block");
        }
        finally
        {
            inflater.end();
        }

        return out.toByteArray();
    }
}
