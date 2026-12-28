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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Journal implements AutoCloseable
{
    private static final Logger log = LoggerFactory.getLogger(Journal.class);
    private static final Pattern NAME = Pattern.compile("journal-(\\d+)\\.dat");

    private final Path directory;
    private final long commitDelayNanos;
    private final boolean force;
    private final Runnable beforeForce;
    private final ReentrantLock channelLock;
    private final ReentrantLock appendLock;
    private final Condition work;
    private final ReentrantLock durableLock;
    private final Condition durableChanged;
    private final Thread writer;
    private Buffer pending;
    private volatile long appended;
    private long written;
    private volatile long durable;
    private volatile Throwable failure;
    private volatile boolean closed;
    private long generation;
    private FileChannel channel;

    /**
     * Opens a new journal generation.
     *
     * @param directory The store directory.
     * @param generation The generation to start.
     * @param commitDelayMillis How long the writer waits for more writes before forcing a batch, 0 for none.
     * @param force Whether batches are forced to disk (false leaves it to the operating system).
     * @param beforeForce Runs before each force, to force the segment files the records point into.
     * @throws IOException If opening fails.
     */
    Journal(Path directory, long generation, long commitDelayMillis, boolean force, Runnable beforeForce) throws IOException
    {
        this.directory = directory;
        this.commitDelayNanos = TimeUnit.MILLISECONDS.toNanos(commitDelayMillis);
        this.force = force;
        this.beforeForce = beforeForce;
        this.channelLock = new ReentrantLock();
        this.appendLock = new ReentrantLock();
        this.work = this.appendLock.newCondition();
        this.durableLock = new ReentrantLock();
        this.durableChanged = this.durableLock.newCondition();
        this.pending = new Buffer(64 * 1024);
        this.generation = generation;
        this.channel = open(directory, generation);
        this.writer = Thread.ofPlatform().name("store-journal").daemon(true).start(this::run);
    }

    /**
     * Returns the journal files of a directory, oldest generation first.
     *
     * @param directory The directory.
     * @return The generations and their files.
     * @throws IOException If listing fails.
     */
    static List<Generation> list(Path directory) throws IOException
    {
        List<Generation> generations = new ArrayList<>();
        try(var files = Files.list(directory))
        {
            for(Path file : (Iterable<Path>) files::iterator)
            {
                Matcher matcher = NAME.matcher(file.getFileName().toString());
                if(matcher.matches())
                {
                    generations.add(new Generation(Long.parseLong(matcher.group(1)), file));
                }
            }
        }

        generations.sort((a, b) -> Long.compare(a.number(), b.number()));
        return generations;
    }

    /**
     * A journal file.
     *
     * @param number Its generation.
     * @param file The file.
     */
    record Generation(long number, Path file)
    {
    }

    /**
     * Opens the file of a generation for appending.
     *
     * @param directory The store directory.
     * @param generation The generation.
     * @return The file.
     * @throws IOException If opening fails.
     */
    private static FileChannel open(Path directory, long generation) throws IOException
    {
        return FileChannel.open(directory.resolve("journal-" + generation + ".dat"), StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
    }

    /**
     * Appends an encoded record (or batch). The caller holds the lock of the collection it changed, so records of one
     * collection reach the journal in the order they were applied.
     *
     * @param frame The encoded record.
     * @return Its position, which is durable once {@link #durable()} reaches it.
     */
    long append(byte[] frame)
    {
        this.appendLock.lock();
        try
        {
            this.check();
            this.pending.write(frame, 0, frame.length);
            long position = ++this.appended;
            this.work.signal();
            return position;
        }
        finally
        {
            this.appendLock.unlock();
        }
    }

    /**
     * Returns the highest durable position.
     *
     * @return The position.
     */
    long durable()
    {
        return this.durable;
    }

    /**
     * Waits until everything appended so far is durable.
     */
    void barrier()
    {
        this.await(this.appended);
    }

    /**
     * Waits until a position is durable.
     *
     * @param position The position.
     * @throws UncheckedIOException If the journal failed, after which nothing past its last force will ever be durable.
     */
    void await(long position)
    {
        if(this.durable >= position)
        {
            return;
        }

        this.durableLock.lock();
        try
        {
            while(this.durable < position)
            {
                this.check();
                this.durableChanged.await(1, TimeUnit.SECONDS);
            }
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the store journal", e);
        }
        finally
        {
            this.durableLock.unlock();
        }
    }

    /**
     * Writes and forces everything appended so far to the current generation, then starts a new one. Writers are
     * held only while the last batch is forced.
     *
     * @return The new generation. A snapshot taken from now on covers everything before it.
     * @throws IOException If writing fails.
     */
    long rotate() throws IOException
    {
        this.channelLock.lock();
        try
        {
            this.appendLock.lock();
            try
            {
                this.check();
                this.writeBatch();
                this.channel.close();
                this.generation++;
                this.channel = open(this.directory, this.generation);
                return this.generation;
            }
            finally
            {
                this.appendLock.unlock();
            }
        }
        finally
        {
            this.channelLock.unlock();
        }
    }

    /**
     * Returns the current generation.
     *
     * @return The generation.
     */
    long generation()
    {
        return this.generation;
    }

    /**
     * Writes batches until the journal is closed or fails.
     */
    private void run()
    {
        while(true)
        {
            this.appendLock.lock();
            try
            {
                while(this.appended == this.written && !this.closed)
                {
                    this.work.await();
                }

                if(this.closed || this.failure != null)
                {
                    return;
                }
            }
            catch(InterruptedException e)
            {
                return;
            }
            finally
            {
                this.appendLock.unlock();
            }

            if(this.commitDelayNanos > 0)
            {
                LockSupport.parkNanos(this.commitDelayNanos);
            }

            this.channelLock.lock();
            try
            {
                if(this.failure == null && !this.closed)
                {
                    this.writeBatch();
                }
            }
            catch(IOException | RuntimeException e)
            {
                this.fail(e);
            }
            finally
            {
                this.channelLock.unlock();
            }
        }
    }

    /**
     * Writes the pending buffer to the current file and forces it. The caller holds the channel lock; the append lock
     * is held only while the buffer is swapped (or for the whole batch, if the caller holds it).
     *
     * @throws IOException If writing fails.
     */
    private void writeBatch() throws IOException
    {
        Buffer batch;
        long target;
        this.appendLock.lock();
        try
        {
            if(this.appended == this.written)
            {
                return;
            }

            // Swapped, not copied, so appenders wait only for the swap, never for a copy of a large batch
            batch = this.pending;
            this.pending = new Buffer(Math.max(64 * 1024, Math.min(batch.size(), 4 * 1024 * 1024)));
            target = this.appended;
            this.written = target;
        }
        finally
        {
            this.appendLock.unlock();
        }

        ByteBuffer buffer = batch.view();
        while(buffer.hasRemaining())
        {
            this.channel.write(buffer);
        }

        if(this.force)
        {
            this.beforeForce.run();
            this.channel.force(false);
        }

        this.markDurable(target);
    }

    /**
     * Marks every position up to one durable and wakes those that wait for it.
     *
     * @param target The position.
     */
    private void markDurable(long target)
    {
        this.durableLock.lock();
        try
        {
            this.durable = target;
            this.durableChanged.signalAll();
        }
        finally
        {
            this.durableLock.unlock();
        }
    }

    /**
     * Stops the journal for good after a failure, and wakes everyone who waits so they learn of it.
     *
     * @param cause The failure.
     */
    private void fail(Throwable cause)
    {
        log.error("The store journal failed; the server stops acknowledging writes", cause);
        this.failure = cause;
        this.durableLock.lock();
        try
        {
            this.durableChanged.signalAll();
        }
        finally
        {
            this.durableLock.unlock();
        }
    }

    /**
     * Refuses to go on if the journal failed or was closed.
     *
     * @throws UncheckedIOException If it failed.
     * @throws IllegalStateException If it was closed.
     */
    private void check()
    {
        if(this.failure != null)
        {
            throw new UncheckedIOException("The store journal failed", this.failure instanceof IOException io ? io : new IOException(this.failure));
        }

        if(this.closed)
        {
            throw new IllegalStateException("The store journal is closed");
        }
    }

    /**
     * Stops the writer without writing what is pending, as a crash would. For tests of recovery.
     */
    void abandon()
    {
        this.stop();
        try
        {
            this.channel.close();
        }
        catch(IOException ignored)
        {
            // Crashing anyway
        }
    }

    @Override
    public void close() throws IOException
    {
        this.channelLock.lock();
        try
        {
            if(this.failure == null && !this.closed)
            {
                this.writeBatch();
            }
        }
        finally
        {
            this.channelLock.unlock();
        }

        this.stop();
        this.channel.close();
    }

    /**
     * Tells the writer to stop and waits up to five seconds for it.
     */
    private void stop()
    {
        this.appendLock.lock();
        try
        {
            this.closed = true;
            this.work.signalAll();
        }
        finally
        {
            this.appendLock.unlock();
        }

        this.durableLock.lock();
        try
        {
            this.durableChanged.signalAll();
        }
        finally
        {
            this.durableLock.unlock();
        }

        try
        {
            this.writer.join(5_000);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
    }

    private static final class Buffer extends ByteArrayOutputStream
    {
        /**
         * Creates an empty batch.
         *
         * @param size The bytes it has room for at first.
         */
        Buffer(int size)
        {
            super(size);
        }

        /**
         * Returns the bytes written so far, without copying them.
         *
         * @return The bytes.
         */
        ByteBuffer view()
        {
            return ByteBuffer.wrap(this.buf, 0, this.count);
        }
    }
}
