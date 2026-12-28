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
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.files.Blobs;
import net.nosial.socialbox.files.FileFormat;
import net.nosial.socialbox.interfaces.FileKey;
import net.nosial.socialbox.files.SocialboxFileFormat;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ArchiveSet implements Closeable
{
    public static final String EXTENSION = SocialboxFileFormat.ARCHIVE_EXTENSION;
    private static final Pattern PART = Pattern.compile("^(.+)\\.(\\d{6})" + Pattern.quote(EXTENSION) + "$");
    private static final Set<Path> LOCKED = Collections.synchronizedSet(new HashSet<>());

    private final Path directory;
    private final String name;
    private final ArchiveOptions options;
    private final Function<FileFormat.Header, FileKey> keys;
    private final boolean writable;
    private final List<ArchiveFile> parts;
    private final FileChannel lockChannel;
    private final FileLock lock;
    private final Path lockPath;

    /**
     * Creates an archive set with the specified storage location, configuration, key mapping, access mode,
     * archive parts, and lock resources.
     *
     * @param directory the directory containing the archive set
     * @param name the name of the archive set
     * @param options the archive options used to configure the set
     * @param keys the function used to derive file keys from archive file headers
     * @param writable whether the archive set is opened for write access
     * @param parts the archive files that make up the set
     * @param lockChannel the file channel associated with the archive lock
     * @param lock the file lock held for this archive set
     * @param lockPath the path to the lock file
     */
    private ArchiveSet(Path directory, String name, ArchiveOptions options, Function<FileFormat.Header, FileKey> keys, boolean writable,
                       List<ArchiveFile> parts, FileChannel lockChannel, FileLock lock, Path lockPath)
    {
        this.directory = directory;
        this.name = name;
        this.options = options;
        this.keys = keys;
        this.writable = writable;
        this.parts = new ArrayList<>(parts);
        this.lockChannel = lockChannel;
        this.lock = lock;
        this.lockPath = lockPath;
    }

    // Opening

    /**
     * Opens an archive to append to, creating it if it does not exist.
     *
     * @param directory The directory.
     * @param name The archive's name (its first part's file name without the extension).
     * @param options How new parts are written (their locks included).
     * @param keys Gives each existing part's key from its header.
     * @return The archive.
     * @throws IOException If it cannot be opened.
     * @throws IllegalStateException If another writer has it open.
     */
    public static ArchiveSet open(Path directory, String name, ArchiveOptions options, Function<FileFormat.Header, FileKey> keys) throws IOException
    {
        Files.createDirectories(directory);
        Path lockPath = directory.resolve(name + EXTENSION + ".lock").toAbsolutePath().normalize();
        if(!LOCKED.add(lockPath))
        {
            throw new IllegalStateException("The archive " + name + " is already open for writing");
        }

        FileChannel lockChannel = null;
        FileLock lock = null;
        try
        {
            lockChannel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            try
            {
                lock = lockChannel.tryLock();
            }
            catch(OverlappingFileLockException e)
            {
                lock = null;
            }

            if(lock == null)
            {
                throw new IllegalStateException("The archive " + name + " is open for writing elsewhere");
            }

            List<ArchiveFile> parts = openParts(directory, name, keys, true, options.checkpointEvery());
            if(parts.isEmpty())
            {
                parts.add(ArchiveFile.create(partPath(directory, name, 1), options, 1, 1));
            }

            ArchiveSet set = new ArchiveSet(directory, name, options, keys, true, parts, lockChannel, lock, lockPath);
            set.verify();
            return set;
        }
        catch(IOException | RuntimeException e)
        {
            if(lock != null)
            {
                lock.release();
            }

            if(lockChannel != null)
            {
                lockChannel.close();
            }

            LOCKED.remove(lockPath);
            throw e;
        }
    }

    /**
     * Opens an archive to append to, every part under one key.
     *
     * @param directory The directory.
     * @param name The name.
     * @param options How new parts are written.
     * @param key The key of every part, null in the clear.
     * @return The archive.
     * @throws IOException If it cannot be opened.
     */
    public static ArchiveSet open(Path directory, String name, ArchiveOptions options, FileKey key) throws IOException
    {
        return open(directory, name, options, header -> key);
    }

    /**
     * Opens an archive for reading only (another process may be writing it).
     *
     * @param directory The directory.
     * @param name The name.
     * @param keys Gives each part's key from its header.
     * @return The archive.
     * @throws IOException If it cannot be read.
     */
    public static ArchiveSet read(Path directory, String name, Function<FileFormat.Header, FileKey> keys) throws IOException
    {
        List<ArchiveFile> parts = openParts(directory, name, keys, false, ArchiveOptions.DEFAULT_CHECKPOINT_EVERY);
        if(parts.isEmpty())
        {
            throw new NoSuchFileException(partPath(directory, name, 1).toString());
        }

        ArchiveSet set = new ArchiveSet(directory, name, null, keys, false, parts, null, null, null);
        set.verify();
        return set;
    }

    /**
     * Opens an archive for reading only, every part under one key.
     *
     * @param directory The directory.
     * @param name The name.
     * @param key The key, null in the clear.
     * @return The archive.
     * @throws IOException If it cannot be read.
     */
    public static ArchiveSet read(Path directory, String name, FileKey key) throws IOException
    {
        return read(directory, name, header -> key);
    }

    /**
     * Lists the archives of a directory by name.
     *
     * @param directory The directory.
     * @return The names.
     * @throws IOException If listing fails.
     */
    public static List<String> list(Path directory) throws IOException
    {
        if(!Files.isDirectory(directory))
        {
            return List.of();
        }

        try(var files = Files.list(directory))
        {
            return files.map(path -> path.getFileName().toString()).filter(file -> file.endsWith(EXTENSION) && !PART.matcher(file).matches())
                    .map(file -> file.substring(0, file.length() - EXTENSION.length())).sorted().toList();
        }
    }

    /**
     * Returns the path of a part.
     *
     * @param directory The directory.
     * @param name The archive's name.
     * @param part The part's number, from 1.
     * @return The path.
     */
    public static Path partPath(Path directory, String name, int part)
    {
        return directory.resolve(part == 1 ? name + EXTENSION : String.format("%s.%06d%s", name, part, EXTENSION));
    }

    /**
     * Opens all archive parts for the specified archive name in numeric order.
     * Only the newest part is opened for writing when writable access is requested;
     * all earlier parts are opened read-only. If opening any part fails, all parts
     * opened by this method are closed before the exception is rethrown.
     *
     * @param directory the directory containing the archive part files
     * @param name the archive name used to identify matching part files
     * @param keys the function used to derive file keys from archive headers
     * @param writable whether the newest archive part should be opened for writing
     * @param checkpointEvery the checkpoint interval to use when opening archive files
     * @return the opened archive parts, sorted by part number
     * @throws IOException if listing the directory, opening a part, or closing an already opened part fails
     */
    private static List<ArchiveFile> openParts(Path directory, String name, Function<FileFormat.Header, FileKey> keys, boolean writable,
                                               int checkpointEvery) throws IOException
    {
        List<Integer> numbers = new ArrayList<>();
        if(Files.exists(partPath(directory, name, 1)))
        {
            numbers.add(1);
        }

        if(Files.isDirectory(directory))
        {
            try(var files = Files.list(directory))
            {
                files.forEach(path ->
                {
                    Matcher matcher = PART.matcher(path.getFileName().toString());
                    if(matcher.matches() && matcher.group(1).equals(name))
                    {
                        numbers.add(Integer.parseInt(matcher.group(2)));
                    }
                });
            }
        }

        numbers.sort(Comparator.naturalOrder());
        List<ArchiveFile> parts = new ArrayList<>();
        try
        {
            for(int i = 0; i < numbers.size(); i++)
            {
                // Only the newest part is appended to
                boolean last = i == numbers.size() - 1;
                parts.add(ArchiveFile.open(partPath(directory, name, numbers.get(i)), keys, writable && last, checkpointEvery));
            }
        }
        catch(IOException | RuntimeException e)
        {
            for(ArchiveFile part : parts)
            {
                part.close();
            }

            throw e;
        }

        return parts;
    }

    /**
     * Checks that the parts belong together, one archive identity, part numbers as named, sequence numbers that
     * continue from part to part.
     */
    private void verify()
    {
        UUID identity = null;
        long nextSeq = 1;
        for(ArchiveFile part : this.parts)
        {
            if(identity == null)
            {
                identity = part.getArchiveUuid();
            }
            else if(!identity.equals(part.getArchiveUuid()))
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, part.getPath() + " belongs to another archive");
            }

            if(!partPath(this.directory, this.name, part.getPart()).getFileName().equals(part.getPath().getFileName()))
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, part.getPath() + " is not part " + part.getPart());
            }

            if(part.getFirstSeq() < nextSeq)
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, part.getPath() + " repeats sequence numbers of an earlier part");
            }

            nextSeq = part.getNextSeq();
        }
    }

    /**
     * Appends a record.
     *
     * @param record The record.
     * @return Its sequence number.
     */
    public synchronized long append(ArchiveRecord record)
    {
        return this.append(record, List.of());
    }

    /**
     * Appends a record with its blobs; they are written into the same part, streamed.
     *
     * @param record The record.
     * @param blobs Its blobs, written before it.
     * @return Its sequence number.
     */
    public synchronized long append(ArchiveRecord record, List<Blobs.Source> blobs)
    {
        this.requireWritable();
        try
        {
            ArchiveFile last = this.writablePart();
            List<BlobReference> refs = new ArrayList<>(record.blobs());
            for(Blobs.Source blob : blobs)
            {
                refs.add(last.appendBlob(blob));
            }

            return last.append(blobs.isEmpty() ? record : record.withBlobs(refs));
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns an archive part that can be written to.
     * <p>
     * If the current last part has not reached the configured maximum size and is not damaged,
     * that part is returned. Otherwise, the current last part is flushed and a new archive part
     * is created, added to the parts list, and returned. The new part continues from the highest
     * next sequence value found among existing parts and uses the existing archive UUID when it
     * differs from the configured options.
     *
     * @return the existing writable archive part, or a newly created archive part ready for writing
     * @throws IOException if the current part cannot be flushed or the new part cannot be created
     */
    private ArchiveFile writablePart() throws IOException
    {
        ArchiveFile last = this.parts.getLast();
        if(last.getSize() < this.options.partMaxBytes() && !last.isDamaged())
        {
            return last;
        }

        last.flush();
        int number = last.getPart() + 1;
        long firstSeq = this.parts.stream().mapToLong(ArchiveFile::getNextSeq).max().orElse(1);
        ArchiveOptions options = this.options;
        if(!last.getArchiveUuid().equals(options.archiveUuid()))
        {
            options = new ArchiveOptions(last.getArchiveUuid(), options.type(), options.locks(), options.compress(), options.blockSize(),
                    options.partMaxBytes(), options.checkpointEvery(), options.properties());
        }

        ArchiveFile next = ArchiveFile.create(partPath(this.directory, this.name, number), options, number, firstSeq);
        this.parts.add(next);
        return next;
    }

    /**
     * Writes what is buffered and syncs it, every record appended so far survives a crash.
     */
    public synchronized void flush()
    {
        if(!this.writable)
        {
            return;
        }

        try
        {
            this.parts.getLast().flush();
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns whether records wait to be written.
     *
     * @return True if a flush would write something.
     */
    public synchronized boolean isDirty()
    {
        return this.writable && this.parts.getLast().isDirty();
    }

    /**
     * Rewrites the locks of every part (after a key rotation, every part comes under the newest key) without moving
     * anything else.
     *
     * @param locks The new locks.
     */
    public synchronized void rewrap(List<FileKey> locks)
    {
        this.requireWritable();
        try
        {
            for(int i = 0; i < this.parts.size(); i++)
            {
                ArchiveFile part = this.parts.get(i);
                if(part.getHeader().isEncrypted())
                {
                    if(i < this.parts.size() - 1)
                    {
                        // Older parts are open for reading; reopen each for writing just long enough to rewrite its header
                        part.close();
                        try(ArchiveFile writable = ArchiveFile.open(part.getPath(), this.keys, true, this.options.checkpointEvery()))
                        {
                            writable.rewrap(locks);
                        }

                        this.parts.set(i, ArchiveFile.open(part.getPath(), header -> locks.getFirst(), false, this.options.checkpointEvery()));
                    }
                    else
                    {
                        part.rewrap(locks);
                    }
                }
            }
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns the newest record of a key, deletions included.
     *
     * @param key The key.
     * @return The record, or null if it was never written.
     */
    public ArchiveRecord get(String key)
    {
        List<ArchiveFile> parts = this.snapshotParts();
        for(int i = parts.size() - 1; i >= 0; i--)
        {
            ArchiveRecord record = parts.get(i).get(key);
            if(record != null)
            {
                return record;
            }
        }

        return null;
    }

    /**
     * Opens a record's blob as a stream, checked as it is read.
     *
     * @param blob The blob.
     * @return The stream.
     */
    public InputStream openBlob(BlobReference blob)
    {
        for(ArchiveFile part : this.snapshotParts())
        {
            if(part.getPart() == blob.part())
            {
                try
                {
                    return part.openBlob(blob);
                }
                catch(IOException e)
                {
                    throw new UncheckedIOException(e);
                }
            }
        }

        throw new IllegalArgumentException("The archive has no part " + blob.part());
    }

    /**
     * Iterates over every record of every part, in order, versions and deletions included.
     *
     * @return The records.
     */
    public Iterable<ArchiveRecord> scan()
    {
        return this.concat(ArchiveFile::scan);
    }

    /**
     * Iterates over the records whose times are in a range, versions and deletions included.
     *
     * @param from The earliest time.
     * @param to The latest time.
     * @return The records.
     */
    public Iterable<ArchiveRecord> between(long from, long to)
    {
        return this.concat(part -> part.between(from, to));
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
        return this.concat(part -> part.range(fromSeq, toSeq));
    }

    /**
     * Returns a page of history, the live records (newest version of each key, deletions left out) made before a time,
     * newest first. It reads blocks from the newest and stops as soon as no older block can hold anything newer than
     * the page, so a page costs one or two blocks however large the archive is.
     *
     * @param before Only records made before this time (ms); {@link Long#MAX_VALUE} for the newest.
     * @param limit The page size.
     * @return The records, newest first.
     */
    public List<ArchiveRecord> before(long before, int limit)
    {
        if(limit <= 0)
        {
            return List.of();
        }

        Set<String> seen = new HashSet<>();
        PriorityQueue<ArchiveRecord> page = new PriorityQueue<>(Comparator.comparingLong(ArchiveRecord::time).thenComparing(ArchiveRecord::key));
        List<ArchiveFile> parts = this.snapshotParts();
        for(int p = parts.size() - 1; p >= 0; p--)
        {
            ArchiveFile part = parts.get(p);
            List<ArchiveRecord> pending = part.pendingRecords();
            for(int i = pending.size() - 1; i >= 0; i--)
            {
                consider(pending.get(i), before, limit, seen, page);
            }

            ArchiveIndex.Snapshot index = part.indexSnapshot();
            for(int b = index.size() - 1; b >= 0; b--)
            {
                ArchiveIndex.Block block = index.get(b);
                if(page.size() >= limit && block.prefixMaxTime() < page.peek().time())
                {
                    // Nothing in this block or any earlier one of the part is newer than the page
                    break;
                }

                List<ArchiveRecord> records = part.readBlock(block);
                for(int i = records.size() - 1; i >= 0; i--)
                {
                    consider(records.get(i), before, limit, seen, page);
                }
            }
        }

        List<ArchiveRecord> result = new ArrayList<>(page);
        result.sort(Comparator.comparingLong(ArchiveRecord::time).thenComparing(ArchiveRecord::key).reversed());
        return result;
    }

    /**
     * Considers an archive record for inclusion in the current page of results.
     * <p>
     * Ignores records whose key has already been seen, records marked as deleted,
     * and records whose time is not older than the specified cutoff. Eligible
     * records are added to the page until the limit is reached. Once the page is
     * full, only records newer than the oldest record currently in the page replace
     * that oldest record.
     *
     * @param record the archive record to evaluate
     * @param before the exclusive time cutoff; only records older than this value are eligible
     * @param limit the maximum number of records to keep in the page
     * @param seen the set of record keys already encountered
     * @param page the priority queue containing the selected records
     */
    private static void consider(ArchiveRecord record, long before, int limit, Set<String> seen, PriorityQueue<ArchiveRecord> page)
    {
        if(!seen.add(record.key()) || record.deleted() || record.time() >= before)
        {
            return;
        }

        if(page.size() < limit)
        {
            page.add(record);
        }
        else if(record.time() > page.peek().time())
        {
            page.poll();
            page.add(record);
        }
    }

    /**
     * Iterates over the live records, the newest version of each key, deletions left out, in the order they were
     * written. It reads the archive twice and keeps 24 bytes per key in memory.
     *
     * @return The records.
     */
    public Iterable<ArchiveRecord> latest()
    {
        DigestMap newest = new DigestMap();
        for(ArchiveRecord record : this.scan())
        {
            newest.put(record.key(), record.deleted() ? -record.seq() : record.seq());
        }

        return () -> new Iterator<>()
        {
            private final Iterator<ArchiveRecord> source = ArchiveSet.this.scan().iterator();
            private ArchiveRecord ahead;

            @Override
            public boolean hasNext()
            {
                while(this.ahead == null && this.source.hasNext())
                {
                    ArchiveRecord record = this.source.next();
                    if(!record.deleted() && newest.get(record.key()) == record.seq())
                    {
                        this.ahead = record;
                    }
                }

                return this.ahead != null;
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
     * Copies the live records of an archive into a new one, blobs included, a compact export, with no older versions
     * and no deletions.
     *
     * @param source The archive to copy.
     * @param directory The directory to write into.
     * @param name The new archive's name.
     * @param options The new archive's options (its locks included).
     * @param replace Whether to replace an archive of that name; otherwise an existing one is refused.
     * @throws IOException If writing fails, or the target exists and is not to be replaced.
     */
    public static void copyLatest(ArchiveSet source, Path directory, String name, ArchiveOptions options, boolean replace) throws IOException
    {
        if(Files.exists(partPath(directory, name, 1)))
        {
            if(!replace)
            {
                throw new FileAlreadyExistsException(partPath(directory, name, 1).toString());
            }

            delete(directory, name);
        }

        try(ArchiveSet target = open(directory, name, options, (Function<FileFormat.Header, FileKey>) header -> null))
        {
            for(ArchiveRecord record : source.latest())
            {
                List<Blobs.Source> blobs = new ArrayList<>();
                for(BlobReference blob : record.blobs())
                {
                    blobs.add(new Blobs.Source(blob.name(), blob.contentType(), blob.size(), () -> source.openBlob(blob)));
                }

                target.append(new ArchiveRecord(record.key(), 0, record.type(), record.time(), false, record.object()), blobs);
            }
        }
    }

    /**
     * Rewrites the archive with only its live records (the newest version of each key), blobs included, then swaps it
     * in place of the old parts. The archive stays open.
     */
    public synchronized void compact()
    {
        this.requireWritable();
        String temporary = this.name + ".compacting-" + HexFormat.of().formatHex(Cryptography.randomBytes(4));
        try
        {
            this.flush();
            ArchiveOptions options = this.options;
            UUID identity = this.parts.getFirst().getArchiveUuid();
            options = new ArchiveOptions(identity, this.parts.getFirst().getType(), options.locks(), options.compress(), options.blockSize(),
                    options.partMaxBytes(), options.checkpointEvery(), this.parts.getFirst().getProperties());
            copyLatest(this, this.directory, temporary, options, true);
            for(ArchiveFile part : this.parts)
            {
                part.close();
            }

            this.parts.clear();
            delete(this.directory, this.name);
            for(int number = 1; Files.exists(partPath(this.directory, temporary, number)); number++)
            {
                Files.move(partPath(this.directory, temporary, number), partPath(this.directory, this.name, number), StandardCopyOption.ATOMIC_MOVE);
            }

            Files.deleteIfExists(this.directory.resolve(temporary + EXTENSION + ".lock"));
            this.parts.addAll(openParts(this.directory, this.name, this.keys, true, this.options.checkpointEvery()));
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Deletes the stored part files associated with the specified name from the given directory.
     *
     * @param directory the directory containing the files to delete
     * @param name the logical file name whose associated part files should be deleted
     * @throws IOException if an I/O error occurs while deleting files or listing the directory
     */
    private static void delete(Path directory, String name) throws IOException
    {
        Files.deleteIfExists(partPath(directory, name, 1));
        try(var files = Files.list(directory))
        {
            for(Path path : files.toList())
            {
                Matcher matcher = PART.matcher(path.getFileName().toString());
                if(matcher.matches() && matcher.group(1).equals(name))
                {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    /**
     * Returns the number of records in all parts, versions and deletions included.
     *
     * @return The count.
     */
    public long getRecords()
    {
        return this.snapshotParts().stream().mapToLong(ArchiveFile::getRecords).sum();
    }

    /**
     * Returns the highest sequence number written, 0 for an empty archive.
     *
     * @return The number.
     */
    public long getLastSeq()
    {
        return this.snapshotParts().stream().mapToLong(ArchiveFile::getNextSeq).max().orElse(1) - 1;
    }

    /**
     * Returns the parts.
     *
     * @return The parts, first to last.
     */
    public List<ArchiveFile> getParts()
    {
        return this.snapshotParts();
    }

    /**
     * Returns what the archive holds, from its sealed description.
     *
     * @return The type.
     */
    public String getType()
    {
        return this.snapshotParts().getFirst().getType();
    }

    /**
     * Returns the archive's name.
     *
     * @return The name.
     */
    public String getName()
    {
        return this.name;
    }

    /**
     * Writes what is buffered, closes every part and releases the writer's lock.
     *
     * @throws IOException If closing fails.
     */
    @Override
    public synchronized void close() throws IOException
    {
        IOException failure = null;
        for(ArchiveFile part : this.parts)
        {
            try
            {
                part.close();
            }
            catch(IOException e)
            {
                failure = e;
            }
        }

        if(this.lock != null)
        {
            this.lock.release();
            this.lockChannel.close();
            LOCKED.remove(this.lockPath);
        }

        if(failure != null)
        {
            throw failure;
        }
    }

    /**
     * Returns an unmodifiable snapshot of the current archive file parts.
     *
     * @return an immutable copy of the current parts list
     */
    private synchronized List<ArchiveFile> snapshotParts()
    {
        return List.copyOf(this.parts);
    }

    /**
     * Ensures that this archive is open for writing.
     *
     * @throws IllegalStateException if this archive is open for reading
     */
    private void requireWritable()
    {
        if(!this.writable)
        {
            throw new IllegalStateException("The archive " + this.name + " is open for reading");
        }
    }

    private Iterable<ArchiveRecord> concat(Function<ArchiveFile, Iterable<ArchiveRecord>> each)
    {
        List<ArchiveFile> snapshot = this.snapshotParts();
        return () -> new Iterator<>()
        {
            private int next;
            private Iterator<ArchiveRecord> current = Collections.emptyIterator();

            @Override
            public boolean hasNext()
            {
                while(!this.current.hasNext() && this.next < snapshot.size())
                {
                    this.current = each.apply(snapshot.get(this.next++)).iterator();
                }

                return this.current.hasNext();
            }

            @Override
            public ArchiveRecord next()
            {
                if(!this.hasNext())
                {
                    throw new NoSuchElementException();
                }

                return this.current.next();
            }
        };
    }

    /**
     * Maps keys, by a 128-bit digest, to a number in flat arrays, 24 bytes per key and no boxing, so the newest version
     * of tens of millions of keys fits in a few hundred megabytes.
     */
    private static final class DigestMap
    {
        private long[] high = new long[1 << 16];
        private long[] low = new long[1 << 16];
        private long[] values = new long[1 << 16];
        private boolean[] used = new boolean[1 << 16];
        private int size;

        void put(String key, long value)
        {
            if(this.size * 2 >= this.used.length)
            {
                this.grow();
            }

            long[] digest = digest(key);
            int slot = this.slot(digest);
            if(!this.used[slot])
            {
                this.used[slot] = true;
                this.high[slot] = digest[0];
                this.low[slot] = digest[1];
                this.size++;
            }

            this.values[slot] = value;
        }

        long get(String key)
        {
            long[] digest = digest(key);
            int slot = this.slot(digest);
            return this.used[slot] ? this.values[slot] : Long.MIN_VALUE;
        }

        private int slot(long[] digest)
        {
            int mask = this.used.length - 1;
            int slot = Long.hashCode(digest[0]) & mask;
            while(this.used[slot] && (this.high[slot] != digest[0] || this.low[slot] != digest[1]))
            {
                slot = (slot + 1) & mask;
            }

            return slot;
        }

        private void grow()
        {
            long[] high = this.high;
            long[] low = this.low;
            long[] values = this.values;
            boolean[] used = this.used;
            int capacity = used.length * 2;
            this.high = new long[capacity];
            this.low = new long[capacity];
            this.values = new long[capacity];
            this.used = new boolean[capacity];
            this.size = 0;
            for(int i = 0; i < used.length; i++)
            {
                if(used[i])
                {
                    long[] digest = {high[i], low[i]};
                    int slot = this.slot(digest);
                    this.used[slot] = true;
                    this.high[slot] = high[i];
                    this.low[slot] = low[i];
                    this.values[slot] = values[i];
                    this.size++;
                }
            }
        }

        private static long[] digest(String key)
        {
            byte[] hash = Cryptography.hash(key.getBytes(StandardCharsets.UTF_8));
            return new long[]{ByteBuffer.wrap(hash, 0, 8).getLong(), ByteBuffer.wrap(hash, 8, 8).getLong()};
        }
    }
}
