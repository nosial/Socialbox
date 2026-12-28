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

package net.nosial.socialbox.client.classes;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.NonWritableChannelException;
import java.nio.channels.SeekableByteChannel;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.LongFunction;

public final class FileStream implements SeekableByteChannel
{
    private static final int AHEAD = 4;

    private final long size;
    private final int chunkSize;
    private final long chunkCount;
    private final LongFunction<byte[]> fetch;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<Long, Future<byte[]>> chunks = new HashMap<>();
    private long position;
    private boolean open = true;

    /**
     * Constructs a new FileStream instance.
     *
     * @param size The total size of the file in bytes.
     * @param chunkSize The size of each chunk in bytes.
     * @param fetch A function that retrieves a chunk of data as a byte array given its index.
     */
    public FileStream(long size, int chunkSize, LongFunction<byte[]> fetch)
    {
        this.size = size;
        this.chunkSize = chunkSize;
        this.chunkCount = size / chunkSize + 1;
        this.fetch = fetch;
    }

    @Override
    public synchronized int read(ByteBuffer target) throws IOException
    {
        this.requireOpen();
        if(this.position >= this.size)
        {
            return -1;
        }

        long index = this.position / this.chunkSize;
        byte[] chunk = this.chunk(index);
        int offset = (int) (this.position - index * this.chunkSize);
        int count = Math.min(target.remaining(), chunk.length - offset);
        target.put(chunk, offset, count);
        this.position += count;
        return count;
    }

    /**
     * Retrieves the chunk of data at the specified index, downloading it if not already cached.
     * This method ensures only the necessary chunks are cached, based on the given index and a predefined range.
     *
     * @param index The index of the chunk to retrieve. Must be within the valid range of chunk indices.
     * @return A byte array representing the data of the requested chunk.
     * @throws IOException If an error occurs while downloading the chunk, or if the thread is interrupted.
     */
    private byte[] chunk(long index) throws IOException
    {
        this.chunks.keySet().removeIf(cached -> cached < index || cached > index + AHEAD);
        for(long ahead = index; ahead <= Math.min(index + AHEAD, this.chunkCount - 1); ahead++)
        {
            long wanted = ahead;
            this.chunks.computeIfAbsent(wanted, key -> this.executor.submit(() -> this.fetch.apply(wanted)));
        }

        try
        {
            return this.chunks.get(index).get();
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while a chunk downloaded");
        }
        catch(ExecutionException e)
        {
            this.chunks.remove(index);
            if(e.getCause() instanceof RuntimeException runtime)
            {
                throw runtime;
            }

            throw new IOException("A chunk failed to download", e.getCause());
        }
    }

    @Override
    public int write(ByteBuffer source)
    {
        throw new NonWritableChannelException();
    }

    @Override
    public synchronized long position() throws IOException
    {
        this.requireOpen();
        return this.position;
    }

    @Override
    public synchronized FileStream position(long position) throws IOException
    {
        this.requireOpen();
        if(position < 0)
        {
            throw new IllegalArgumentException("Negative position");
        }

        this.position = position;
        return this;
    }

    @Override
    public synchronized long size() throws IOException
    {
        this.requireOpen();
        return this.size;
    }

    @Override
    public SeekableByteChannel truncate(long size)
    {
        throw new NonWritableChannelException();
    }

    @Override
    public synchronized boolean isOpen()
    {
        return this.open;
    }

    @Override
    public synchronized void close()
    {
        this.open = false;
        this.chunks.clear();
        this.executor.shutdownNow();
    }

    /**
     * Ensures that the channel is open before proceeding with any operation.
     * If the channel is closed, this method throws a {@link ClosedChannelException}.
     *
     * @throws ClosedChannelException if the channel is not open.
     */
    private void requireOpen() throws ClosedChannelException
    {
        if(!this.open)
        {
            throw new ClosedChannelException();
        }
    }
}
