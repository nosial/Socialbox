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

package net.nosial.socialbox.server.classes.stores;

import net.nosial.socialbox.server.classes.configuration.StoreConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class TransientStore
{
    private static final Logger log = LoggerFactory.getLogger(TransientStore.class);
    private static final String SNAPSHOT = "snapshot.dat";

    private static volatile TransientStore instance;

    private final StoreConfiguration configuration;
    private final Path directory;
    private final ReadWriteLock lock;
    private final Map<String, Data> collections;
    private final Segments segments;
    private final AtomicLong inlineBytes;
    private final ScheduledExecutorService scheduler;
    private final Object snapshotMonitor;
    private final Journal journal;
    private Set<Integer> retired;
    private volatile boolean closed;

    /**
     * Creates a store instance using the supplied configuration, initializes its storage directory and in-memory state,
     * loads any existing snapshot and journal data, opens a new journal generation, and starts the background snapshot
     * scheduler.
     *
     * @param configuration The store configuration that supplies the storage path, durability settings, commit delay,
     *                      and snapshot interval.
     * @throws IOException If the storage directory cannot be created, existing store data cannot be loaded, or the
     *                     journal cannot be initialized.
     */
    private TransientStore(StoreConfiguration configuration) throws IOException
    {
        this.configuration = configuration;
        this.directory = configuration.path();
        Files.createDirectories(this.directory);
        this.lock = new ReentrantReadWriteLock();
        this.collections = new ConcurrentHashMap<>();
        this.segments = new Segments(this.directory);
        this.inlineBytes = new AtomicLong();
        this.snapshotMonitor = new Object();
        this.retired = Set.of();
        long generation = this.load();
        this.journal = new Journal(this.directory, generation, configuration.commitDelay(), configuration.durability() != StoreConfiguration.Durability.NONE, this.segments::force);
        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable ->
        {
            Thread thread = new Thread(runnable, "store-snapshots");
            thread.setDaemon(true);
            return thread;
        });

        this.scheduler.scheduleWithFixedDelay(this::snapshotQuietly, configuration.snapshotInterval(), configuration.snapshotInterval(), TimeUnit.MILLISECONDS);
    }

    /**
     * Opens the store. Call once at startup, before anything uses it.
     *
     * @param configuration The configuration.
     */
    public static synchronized void open(StoreConfiguration configuration)
    {
        if(instance != null)
        {
            return;
        }

        try
        {
            long started = System.currentTimeMillis();
            instance = new TransientStore(configuration);
            log.info("Opened the store at {} in {} ms ({} collections, {} bytes in memory, {} bytes in segments)", configuration.path(),
                    System.currentTimeMillis() - started, instance.collections.size(), instance.inlineBytes.get(), instance.segments.size());
        }
        catch(IOException e)
        {
            throw new UncheckedIOException("Failed to open the store at " + configuration.path(), e);
        }
    }

    /**
     * Returns the open store.
     *
     * @return The store.
     * @throws IllegalStateException If it is not open.
     */
    public static TransientStore get()
    {
        TransientStore store = instance;
        if(store == null)
        {
            throw new IllegalStateException("The store is not open");
        }

        return store;
    }

    /**
     * Returns whether the store is open.
     *
     * @return True if open.
     */
    public static boolean isOpen()
    {
        return instance != null;
    }

    /**
     * Writes a final snapshot and closes the store, so what was in memory is on disk.
     */
    public static synchronized void shutdown()
    {
        TransientStore store = instance;
        if(store == null)
        {
            return;
        }

        instance = null;
        store.close();
    }

    /**
     * Drops the open store without a snapshot, as a crash would. What passed a {@link #barrier()} survives, and writes
     * still waiting for the next group commit may not. For tests of recovery.
     */
    static synchronized void crash()
    {
        TransientStore store = instance;
        if(store == null)
        {
            return;
        }

        instance = null;
        store.scheduler.shutdownNow();
        try
        {
            store.closed = true;
            store.journal.abandon();
            store.segments.close();
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns a map collection.
     *
     * @param name The collection's name.
     * @param type The value type.
     * @param <V> The value type.
     * @return The map.
     */
    public static <V> StoreMap<V> map(String name, Class<V> type)
    {
        return new StoreMap<>(name, type);
    }

    /**
     * Returns a stream collection.
     *
     * @param name The collection's name.
     * @param type The value type.
     * @param <V> The value type.
     * @return The stream.
     */
    public static <V> StoreStream<V> stream(String name, Class<V> type)
    {
        return new StoreStream<>(name, type);
    }

    /**
     * Returns a queue collection.
     *
     * @param name The collection's name.
     * @param type The value type.
     * @param <V> The value type.
     * @return The queue.
     */
    public static <V> StoreQueue<V> queue(String name, Class<V> type)
    {
        return new StoreQueue<>(name, type);
    }

    /**
     * Returns the untyped data of a collection, creating it.
     *
     * @param name The name.
     * @param collectionType The collection type.
     * @return The data.
     */
    Data data(String name, Data.CollectionType collectionType)
    {
        Data data = this.collections.computeIfAbsent(name, ignored -> new Data(name, collectionType));
        if(data.collectionType != collectionType)
        {
            throw new IllegalStateException("Store collection " + name + " is a " + data.collectionType + ", not a " + collectionType);
        }

        return data;
    }

    /**
     * Stores a value's bytes in memory while it is small and the budget allows, else in a segment file.
     *
     * @param bytes The bytes.
     * @return The value.
     */
    Value value(byte[] bytes)
    {
        if(bytes.length <= this.configuration.inlineMax() && this.inlineBytes.get() + bytes.length <= this.configuration.memoryBudget())
        {
            this.inlineBytes.addAndGet(bytes.length);
            return new Value.Inline(bytes);
        }

        return this.segments.write(bytes);
    }

    /**
     * Returns a value's bytes.
     *
     * @param value The value.
     * @return The bytes.
     */
    byte[] bytes(Value value)
    {
        return switch(value)
        {
            case Value.Inline inline -> inline.bytes();
            case Value.Spilled spilled -> this.segments.read(spilled);
        };
    }

    /**
     * Forgets a value that is no longer referenced.
     *
     * @param value The value, may be null.
     */
    void release(Value value)
    {
        switch(value)
        {
            case null -> { }
            case Value.Inline inline -> this.inlineBytes.addAndGet(-inline.bytes().length);
            case Value.Spilled spilled -> this.segments.account(spilled, -1);
        }
    }

    /**
     * Counts a value loaded from disk.
     *
     * @param value The value, may be null.
     */
    private void adopt(Value value)
    {
        switch(value)
        {
            case null -> { }
            case Value.Inline inline -> this.inlineBytes.addAndGet(inline.bytes().length);
            case Value.Spilled spilled -> this.segments.account(spilled, 1);
        }
    }

    /**
     * Runs a mutation of one owner's contents in a collection. The record is built, applied to memory and appended to
     * the journal as one step under that owner's lock, so concurrent writers of the owner keep their order and
     * snapshots never see half of it; other owners are not held up. Inside {@link #atomically(Supplier)} the record
     * joins the group's batch instead, and the owner stays locked until the group ends.
     * <p>
     * The mutation is not yet durable when this returns; nothing that reveals it may leave the server before
     * {@link #barrier()}.
     *
     * @param data The collection.
     * @param owner The owner the record changes.
     * @param factory Builds the record from the collection's current state (for example the next sequence number),
     *                or returns null to change nothing.
     * @return The record applied, or null.
     */
    Record mutate(Data data, String owner, Function<Data, Record> factory)
    {
        Group group = GROUP.isBound() ? GROUP.get() : null;
        this.lock.readLock().lock();
        try
        {
            if(this.closed)
            {
                throw new IllegalStateException("The store is closed");
            }

            ReentrantLock lock = data.lock(owner);
            lock.lock();
            boolean held = false;
            try
            {
                Record record = factory.apply(data);
                if(record == null)
                {
                    return null;
                }

                byte[] encoded = record.encode();
                List<Value> released = new ArrayList<>(1);
                data.apply(record, released::add);
                released.forEach(this::release);
                if(group != null)
                {
                    group.frames.add(encoded);
                    group.locked.add(lock);
                    held = true;
                }
                else
                {
                    this.journal.append(encoded);
                }

                return record;
            }
            finally
            {
                if(!held)
                {
                    lock.unlock();
                }
            }
        }
        finally
        {
            this.lock.readLock().unlock();
        }
    }

    /**
     * The mutations of one {@link #atomically(Supplier)} call.
     */
    private static final class Group
    {
        final List<byte[]> frames = new ArrayList<>();
        final List<ReentrantLock> locked = new ArrayList<>();
    }

    private static final ScopedValue<Group> GROUP = ScopedValue.newInstance();

    /**
     * Runs several mutations as one. They reach the journal as a single batch, so recovery replays all of them or
     * none, and every collection they touch stays locked until the last one is applied. Use it for changes that must
     * not tear, such as an outbound item and the result that deduplicates it. Groups nest into the outermost one.
     * <p>
     * Owners are locked in the order the body touches them; groups that touch the same collections must touch them in
     * the same order, and at most one owner per collection.
     *
     * @param body The mutations.
     * @param <T> The result type.
     * @return The body's result.
     */
    public static <T> T atomically(Supplier<T> body)
    {
        if(GROUP.isBound())
        {
            return body.get();
        }

        TransientStore store = get();
        Group group = new Group();
        try
        {
            return ScopedValue.where(GROUP, group).call(body::get);
        }
        finally
        {
            try
            {
                // Memory already holds what the body applied, so the journal must too, even if the body failed after
                if(group.frames.size() == 1)
                {
                    store.journal.append(group.frames.getFirst());
                }
                else if(!group.frames.isEmpty())
                {
                    store.journal.append(Record.batch(group.frames).encode());
                }
            }
            finally
            {
                for(int i = group.locked.size() - 1; i >= 0; i--)
                {
                    group.locked.get(i).unlock();
                }
            }
        }
    }

    /**
     * Runs several mutations as one.
     *
     * @param body The mutations.
     * @see #atomically(Supplier)
     */
    public static void atomically(Runnable body)
    {
        atomically(() ->
        {
            body.run();
            return null;
        });
    }

    /**
     * Waits until every mutation made so far, by any thread, is on disk. The server calls this before an answer, a
     * push or a receipt leaves it, so nothing it reveals can be lost by a crash. It costs at most one group commit.
     * Does nothing while the store is not open.
     */
    public static void barrier()
    {
        TransientStore store = instance;
        if(store != null)
        {
            store.journal.barrier();
        }
    }

    /**
     * Forces everything written so far to disk.
     */
    public void flush()
    {
        this.journal.barrier();
    }

    /**
     * Attempts to write a store snapshot and suppresses any runtime failure.
     */
    private void snapshotQuietly()
    {
        try
        {
            this.snapshot();
        }
        catch(RuntimeException e)
        {
            log.error("Failed to snapshot the store", e);
        }
    }

    /**
     * Writes a snapshot of the whole store, compacting sparse segments, and drops the journals it covers. Writers keep
     * going meanwhile, because the journal rotates to a new generation first, each collection is copied under its own
     * lock, and recovery replays that generation on top of the snapshot (every operation is safe to replay twice).
     */
    public void snapshot()
    {
        synchronized(this.snapshotMonitor)
        {
            if(this.closed)
            {
                return;
            }

            try
            {
                this.writeSnapshot();
            }
            catch(IOException e)
            {
                throw new UncheckedIOException("Failed to snapshot the store", e);
            }
        }
    }

    /**
     * Writes the snapshot; the caller holds the snapshot monitor.
     *
     * @throws IOException If writing fails.
     */
    private void writeSnapshot() throws IOException
    {
        long started = System.currentTimeMillis();

        // No reader can still hold a place in segments compacted by the previous snapshot
        for(int segment : this.retired)
        {
            this.segments.delete(segment);
        }

        this.retired = Set.of();
        long generation = this.journal.rotate();
        Set<Integer> sparse = this.segments.sparse();
        if(!sparse.isEmpty())
        {
            for(Data data : this.collections.values())
            {
                data.relocate(spilled ->
                {
                    if(!sparse.contains(spilled.segment()))
                    {
                        return spilled;
                    }

                    byte[] bytes = this.segments.read(spilled);
                    this.segments.account(spilled, -1);
                    return this.segments.write(bytes);
                });
            }
        }

        this.segments.force();
        Path temporary = this.directory.resolve(SNAPSHOT + ".tmp");
        long records;
        try(FileChannel channel = FileChannel.open(temporary, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            OutputStream out = new BufferedOutputStream(Channels.newOutputStream(channel), 256 * 1024))
        {
            AtomicLong count = new AtomicLong();
            Consumer<Record> writer = record ->
            {
                try
                {
                    out.write(record.encode());
                    count.incrementAndGet();
                }
                catch(IOException e)
                {
                    throw new UncheckedIOException(e);
                }
            };

            writer.accept(new Record(Record.Op.META, "", "", "", generation, 0, null));
            long now = System.currentTimeMillis();
            for(Data data : this.collections.values())
            {
                data.snapshot(now, writer);
            }

            out.flush();
            channel.force(true);
            records = count.get();
        }

        // Values relocated after the segments were forced above are in the snapshot's places, so force once more
        this.segments.force();
        Files.move(temporary, this.directory.resolve(SNAPSHOT), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        for(Journal.Generation old : Journal.list(this.directory))
        {
            if(old.number() < generation)
            {
                Files.deleteIfExists(old.file());
            }
        }

        this.retired = sparse;
        log.debug("Wrote a store snapshot of {} records in {} ms", records, System.currentTimeMillis() - started);
    }

    /**
     * Loads the snapshot and replays the journals it does not cover.
     *
     * @return The journal generation to start next.
     * @throws IOException If reading fails.
     */
    private long load() throws IOException
    {
        long[] covered = {0};
        long snapshot = this.replay(this.directory.resolve(SNAPSHOT), false, covered);
        long journal = 0;
        long next = covered[0];
        for(Journal.Generation generation : Journal.list(this.directory))
        {
            next = Math.max(next, generation.number() + 1);
            if(generation.number() >= covered[0])
            {
                journal += this.replay(generation.file(), true, null);
            }
        }

        if(snapshot > 0 || journal > 0)
        {
            log.info("Recovered the store: {} snapshot records, {} journal records", snapshot, journal);
        }

        return Math.max(next, 1);
    }

    /**
     * Replays a file of records.
     *
     * @param file The file.
     * @param truncateTail Cut a torn or corrupt tail off the file.
     * @param covered Receives the generation a snapshot covers, may be null.
     * @return The records replayed.
     * @throws IOException If reading fails.
     */
    private long replay(Path file, boolean truncateTail, long[] covered) throws IOException
    {
        if(!Files.exists(file))
        {
            return 0;
        }

        long count = 0;
        long valid = 0;
        try(DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 256 * 1024)))
        {
            Record next;
            while((next = Record.read(in)) != null)
            {
                valid += Record.size(next.encode());
                switch(next.op())
                {
                    case META ->
                    {
                        if(covered != null)
                        {
                            covered[0] = next.seq();
                        }
                    }
                    case BATCH ->
                    {
                        for(Record record : next.unbatch())
                        {
                            this.replayOne(record);
                            count++;
                        }
                    }
                    default ->
                    {
                        this.replayOne(next);
                        count++;
                    }
                }
            }
        }

        if(truncateTail && Files.size(file) > valid)
        {
            log.warn("The store journal {} ends in a torn or corrupt record; dropping {} bytes", file.getFileName(), Files.size(file) - valid);
            try(FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE))
            {
                channel.truncate(valid);
            }
        }

        return count;
    }

    private void replayOne(Record record)
    {
        Data data = this.collections.computeIfAbsent(record.collection(), name -> new Data(name, Data.CollectionType.of(record.op())));
        List<Value> released = new ArrayList<>(1);
        this.adopt(record.value());
        data.apply(record, released::add);
        released.forEach(this::release);
    }

    /**
     * Snapshots and closes the store. Mutations still running finish first; later ones fail.
     */
    private void close()
    {
        this.scheduler.shutdownNow();
        this.lock.writeLock().lock();
        try
        {
            synchronized(this.snapshotMonitor)
            {
                this.journal.barrier();
                this.writeSnapshot();
                this.closed = true;
                this.journal.close();
                for(int segment : this.retired)
                {
                    this.segments.delete(segment);
                }

                this.segments.close();
                log.info("Closed the store: everything it held is on disk");
            }
        }
        catch(IOException | RuntimeException e)
        {
            log.error("Failed to close the store cleanly; the journal still holds what was acknowledged", e);
        }
        finally
        {
            this.lock.writeLock().unlock();
        }
    }

    /**
     * Drops expired map entries everywhere.
     *
     * @return How many were dropped.
     */
    public int purgeExpired()
    {
        long now = System.currentTimeMillis();
        int purged = 0;
        for(Data data : this.collections.values())
        {
            if(data.collectionType == Data.CollectionType.MAP)
            {
                purged += new StoreMap<>(data.name, byte[].class).purgeExpired(now);
            }
        }

        return purged;
    }

    /**
     * Returns the bytes of values held in memory.
     *
     * @return The bytes.
     */
    public long getMemoryBytes()
    {
        return this.inlineBytes.get();
    }
}
