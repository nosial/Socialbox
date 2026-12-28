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

import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.SeekableByteChannel;
import java.util.Arrays;

public final class MemoryChannel implements SeekableByteChannel
{
    private byte[] data;
    private int size;
    private long position;
    private boolean open = true;

    /**
     * Creates an empty channel to write into.
     */
    public MemoryChannel()
    {
        this.data = new byte[4096];
    }

    /**
     * Creates a channel over existing bytes.
     *
     * @param data The bytes; they are not copied.
     */
    public MemoryChannel(byte[] data)
    {
        this.data = data;
        this.size = data.length;
    }

    @Override
    public synchronized int read(ByteBuffer destination) throws ClosedChannelException
    {
        this.ensureOpen();
        if(this.position >= this.size)
        {
            return -1;
        }

        int count = (int) Math.min(destination.remaining(), this.size - this.position);
        destination.put(this.data, (int) this.position, count);
        this.position += count;
        return count;
    }

    @Override
    public synchronized int write(ByteBuffer source) throws ClosedChannelException
    {
        this.ensureOpen();
        int count = source.remaining();
        long end = this.position + count;
        if(end > Integer.MAX_VALUE - 16)
        {
            throw new IllegalStateException("Too large to hold in memory");
        }

        if(end > this.data.length)
        {
            this.data = Arrays.copyOf(this.data, (int) Math.clamp(end, this.data.length * 2L, Integer.MAX_VALUE - 16));
        }

        source.get(this.data, (int) this.position, count);
        this.position = end;
        this.size = (int) Math.max(this.size, end);
        return count;
    }

    @Override
    public synchronized long position()
    {
        return this.position;
    }

    @Override
    public synchronized SeekableByteChannel position(long position)
    {
        this.position = position;
        return this;
    }

    @Override
    public synchronized long size()
    {
        return this.size;
    }

    @Override
    public synchronized SeekableByteChannel truncate(long size)
    {
        this.size = (int) Math.min(this.size, size);
        this.position = Math.min(this.position, this.size);
        return this;
    }

    @Override
    public boolean isOpen()
    {
        return this.open;
    }

    @Override
    public void close()
    {
        this.open = false;
    }

    /**
     * Returns the bytes written.
     *
     * @return A copy of the bytes.
     */
    public synchronized byte[] toByteArray()
    {
        return Arrays.copyOf(this.data, this.size);
    }

    private void ensureOpen() throws ClosedChannelException
    {
        if(!this.open)
        {
            throw new ClosedChannelException();
        }
    }
}
