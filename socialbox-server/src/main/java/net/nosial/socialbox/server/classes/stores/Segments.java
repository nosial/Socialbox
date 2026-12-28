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

import net.nosial.socialbox.files.FileFormat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Segments implements AutoCloseable
{
    private static final Pattern NAME = Pattern.compile("segment-(\\d+)\\.dat");
    private static final long SEGMENT_SIZE = 256L * 1024 * 1024;

    private final Path directory;
    private final Map<Integer, FileChannel> channels;
    private final Map<Integer, AtomicLong> live;
    private final AtomicBoolean dirty;
    private volatile int active;
    private volatile FileChannel activeChannel;

    /**
     * Opens the segments of a directory.
     *
     * @param directory The directory.
     * @throws IOException If opening fails.
     */
    Segments(Path directory) throws IOException
    {
        this.directory = directory;
        this.channels = new ConcurrentHashMap<>();
        this.live = new ConcurrentHashMap<>();
        this.dirty = new AtomicBoolean();
        int highest = 0;
        try(var files = Files.list(directory))
        {
            for(Path file : (Iterable<Path>) files::iterator)
            {
                Matcher matcher = NAME.matcher(file.getFileName().toString());
                if(matcher.matches())
                {
                    int number = Integer.parseInt(matcher.group(1));
                    this.channels.put(number, FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE));
                    this.live.put(number, new AtomicLong());
                    highest = Math.max(highest, number);
                }
            }
        }

        this.open(highest + 1);
    }

    /**
     * Starts a new active segment.
     *
     * @param number Its number.
     * @throws IOException If creating it fails.
     */
    private void open(int number) throws IOException
    {
        FileChannel channel = FileChannel.open(this.directory.resolve("segment-" + number + ".dat"), StandardOpenOption.CREATE,
                StandardOpenOption.READ, StandardOpenOption.WRITE);
        this.channels.put(number, channel);
        this.live.put(number, new AtomicLong());
        this.active = number;
        this.activeChannel = channel;
    }

    /**
     * Appends a value.
     *
     * @param bytes The value.
     * @return Where it is.
     */
    synchronized Value.Spilled write(byte[] bytes)
    {
        try
        {
            if(this.activeChannel.size() + bytes.length > SEGMENT_SIZE && this.activeChannel.size() > 0)
            {
                this.activeChannel.force(false);
                this.open(this.active + 1);
            }

            long offset = this.activeChannel.size();
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while(buffer.hasRemaining())
            {
                this.activeChannel.write(buffer, offset + buffer.position());
            }

            this.live.get(this.active).addAndGet(bytes.length);
            this.dirty.set(true);
            return new Value.Spilled(this.active, offset, bytes.length);
        }
        catch(IOException e)
        {
            throw new UncheckedIOException("Failed to write a store segment", e);
        }
    }

    /**
     * Reads a value.
     *
     * @param spilled Where it is.
     * @return The bytes.
     */
    byte[] read(Value.Spilled spilled)
    {
        FileChannel channel = this.channels.get(spilled.segment());
        if(channel == null)
        {
            throw new IllegalStateException("Store segment " + spilled.segment() + " is missing");
        }

        try
        {
            return FileFormat.readFully(channel, spilled.offset(), spilled.length()).array();
        }
        catch(IOException e)
        {
            throw new UncheckedIOException("Failed to read a store segment", e);
        }
    }

    /**
     * Counts a value as live (while loading) or no longer live.
     *
     * @param spilled The value.
     * @param delta +1 or -1.
     */
    void account(Value.Spilled spilled, int delta)
    {
        AtomicLong counter = this.live.get(spilled.segment());
        if(counter != null)
        {
            counter.addAndGet((long) delta * spilled.length());
        }
    }

    /**
     * Forces written values to disk.
     */
    void force()
    {
        if(!this.dirty.getAndSet(false))
        {
            return;
        }

        try
        {
            this.activeChannel.force(false);
        }
        catch(IOException e)
        {
            this.dirty.set(true);
            throw new UncheckedIOException("Failed to sync a store segment", e);
        }
    }

    /**
     * Returns the segments worth compacting, which are less than half live and neither the active segment nor the one
     * before it (a value written there just before a journal rotation may still be on its way into the new journal).
     *
     * @return Their numbers.
     */
    synchronized Set<Integer> sparse()
    {
        Set<Integer> sparse = new HashSet<>();
        for(Map.Entry<Integer, FileChannel> segment : this.channels.entrySet())
        {
            if(segment.getKey() >= this.active - 1)
            {
                continue;
            }

            try
            {
                long size = segment.getValue().size();
                if(this.live.get(segment.getKey()).get() * 2 < size)
                {
                    sparse.add(segment.getKey());
                }
            }
            catch(IOException e)
            {
                throw new UncheckedIOException(e);
            }
        }

        return sparse;
    }

    /**
     * Deletes a segment no value points to any more.
     *
     * @param number The segment.
     */
    synchronized void delete(int number)
    {
        FileChannel channel = this.channels.remove(number);
        this.live.remove(number);
        if(channel == null)
        {
            return;
        }

        try
        {
            channel.close();
            Files.deleteIfExists(this.directory.resolve("segment-" + number + ".dat"));
        }
        catch(IOException e)
        {
            throw new UncheckedIOException("Failed to delete a store segment", e);
        }
    }

    /**
     * Returns the bytes on disk.
     *
     * @return The total size of the segments.
     */
    long size()
    {
        long size = 0;
        for(FileChannel channel : this.channels.values())
        {
            try
            {
                size += channel.size();
            }
            catch(IOException ignored)
            {
                // Closed meanwhile
            }
        }

        return size;
    }

    @Override
    public synchronized void close() throws IOException
    {
        this.dirty.set(true);
        this.force();
        for(FileChannel channel : this.channels.values())
        {
            channel.close();
        }

        this.channels.clear();
    }
}
