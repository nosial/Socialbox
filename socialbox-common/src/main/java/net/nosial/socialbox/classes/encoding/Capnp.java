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

package net.nosial.socialbox.classes.encoding;

import net.nosial.socialbox.classes.encoding.capnp.CapnpMapper;
import net.nosial.socialbox.interfaces.EncodedInterface;
import org.capnproto.ArrayOutputStream;
import org.capnproto.MessageBuilder;
import org.capnproto.MessageReader;
import org.capnproto.ReaderOptions;
import org.capnproto.Serialize;
import org.capnproto.SerializePacked;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;

public final class Capnp
{
    public static final int MAX_NESTING = 32;
    public static final int MAX_UNPACKED = 64 * 1024 * 1024;
    private static final int MAX_CONTENT_DEPTH = 8;
    private static final int CONTENT_RATIO = 64;
    private static final ScopedValue<Integer> CONTENT_DEPTH = ScopedValue.newInstance();
    public static final int MAX_SEGMENTS = 512;
    private static final int TRAVERSAL_FACTOR = 4;
    private static final int POOLED_BYTES = 256 * 1024;
    private static final ArrayBlockingQueue<ByteBuffer> SCRATCH = new ArrayBlockingQueue<>(32);

    /**
     * Writes a message in the packed encoding.
     *
     * @param message The message.
     * @return The packed bytes.
     */
    public static byte[] pack(MessageBuilder message)
    {
        long words = Serialize.computeSerializedSizeInWords(message);
        int worstCase = Math.toIntExact(words * 10 + 16);
        ByteBuffer pooled = worstCase <= POOLED_BYTES ? SCRATCH.poll() : null;
        ByteBuffer buffer = pooled != null ? pooled : ByteBuffer.allocate(Math.max(worstCase, POOLED_BYTES));

        try
        {
            ArrayOutputStream out = new ArrayOutputStream(buffer);
            SerializePacked.write(out, message);
            out.flush();
            return Arrays.copyOf(buffer.array(), out.getWriteBuffer().position());
        }
        catch(IOException e)
        {
            throw new IllegalStateException("Failed to pack message", e);
        }
        finally
        {
            if(buffer.capacity() == POOLED_BYTES)
            {
                buffer.clear();
                SCRATCH.offer(buffer);
            }
        }
    }

    /**
     * Encodes a protocol record on its own (a sealed payload, a session's information) in the packed encoding, as the
     * struct of its name, see {@link CapnpMapper}.
     *
     * @param value The record.
     * @return The packed bytes.
     */
    public static byte[] encode(Object value)
    {
        if(value instanceof EncodedInterface content && content.encoded() != null)
        {
            return content.encoded();
        }

        CapnpMapper.Binding binding = CapnpMapper.bind(value.getClass());
        MessageBuilder message = new MessageBuilder();
        binding.write(value, message.initRoot(binding.struct().factory()));
        return pack(message);
    }

    /**
     * Decodes a protocol record from untrusted packed bytes.
     *
     * @param data The packed bytes.
     * @param type The record type.
     * @param maxBytes The largest unpacked size accepted.
     * @param <T> The record type.
     * @return The record.
     * @throws IllegalArgumentException If the bytes are malformed.
     */
    public static <T> T decode(byte[] data, Class<T> type, int maxBytes)
    {
        CapnpMapper.Binding binding = CapnpMapper.bind(type);
        MessageReader reader = unpack(data, maxBytes);
        try
        {
            Object value = binding.read(reader.getRoot(binding.struct().factory()));
            return type.cast(value instanceof EncodedInterface content ? content.withEncoded(data) : value);
        }
        catch(IllegalArgumentException e)
        {
            throw e;
        }
        catch(RuntimeException e)
        {
            throw new IllegalArgumentException("Malformed " + type.getSimpleName(), e);
        }
    }

    /**
     * Decodes content that travels as its encoded bytes inside another value. Content may hold content (a forward of a
     * forward), so its depth is bounded, and so is how much its bytes unpack to, since a list may hold many.
     *
     * @param data The packed bytes.
     * @param type The content type.
     * @return The content.
     * @throws IllegalArgumentException If the bytes are malformed or nested too deep.
     */
    public static Object decodeContent(byte[] data, Class<?> type)
    {
        int depth = CONTENT_DEPTH.orElse(0);
        if(depth >= MAX_CONTENT_DEPTH)
        {
            throw new IllegalArgumentException("Content is nested too deep");
        }

        int maxBytes = (int) Math.min(MAX_UNPACKED, 65_536L + (long) data.length * CONTENT_RATIO);
        return ScopedValue.where(CONTENT_DEPTH, depth + 1).call(() -> decode(data, type, maxBytes));
    }

    /**
     * Reads a packed message from untrusted bytes. The message is read in place, without copying its fields.
     *
     * @param data The packed bytes.
     * @param maxBytes The largest unpacked size accepted.
     * @return The message.
     * @throws IllegalArgumentException If the bytes are malformed, too large or carry trailing data.
     */
    public static MessageReader unpack(byte[] data, int maxBytes)
    {
        ByteBuffer unpacked = ByteBuffer.wrap(unpackBytes(data, maxBytes)).order(ByteOrder.LITTLE_ENDIAN);
        checkSegmentTable(unpacked);

        try
        {
            long words = unpacked.remaining() / 8L;
            return Serialize.read(unpacked, new ReaderOptions(Math.max(words * TRAVERSAL_FACTOR, 64), MAX_NESTING));
        }
        catch(IOException | RuntimeException e)
        {
            throw new IllegalArgumentException("Malformed message", e);
        }
    }

    /**
     * Undoes the packed encoding, refusing to produce more than {@code maxBytes}.
     *
     * @param data The packed bytes.
     * @param maxBytes The largest unpacked size accepted.
     * @return The unpacked bytes, a whole number of words.
     * @throws IllegalArgumentException If the bytes are truncated or unpack beyond the limit.
     */
    static byte[] unpackBytes(byte[] data, int maxBytes)
    {
        byte[] out = new byte[Math.clamp(data.length * 2L, 64, maxBytes) & ~7];
        int in = 0;
        int pos = 0;

        while(in < data.length)
        {
            int tag = data[in++] & 0xFF;
            out = ensure(out, pos + 8, maxBytes);

            for(int bit = 0; bit < 8; bit++)
            {
                if((tag & (1 << bit)) != 0)
                {
                    if(in >= data.length)
                    {
                        throw new IllegalArgumentException("Truncated packed word");
                    }

                    out[pos + bit] = data[in++];
                }
            }

            pos += 8;

            if(tag == 0x00 || tag == 0xFF)
            {
                if(in >= data.length)
                {
                    throw new IllegalArgumentException("Truncated packed run");
                }

                int run = (data[in++] & 0xFF) * 8;
                out = ensure(out, pos + run, maxBytes);

                if(tag == 0xFF)
                {
                    if(data.length - in < run)
                    {
                        throw new IllegalArgumentException("Truncated packed run");
                    }

                    System.arraycopy(data, in, out, pos, run);
                    in += run;
                }

                pos += run;
            }
        }

        return pos == out.length ? out : Arrays.copyOf(out, pos);
    }

    /**
     * Ensures that a byte array is large enough to hold the needed number of bytes,
     * while adhering to a maximum byte limit. If the current array is insufficient,
     * it creates and returns a new resized array. The size of the new array is calculated
     * to fit the required number of bytes, staying within the maximum byte limit and
     * rounding down to a multiple of 8 bytes.
     *
     * @param out The current byte array, which may be resized if it is too small.
     * @param needed The minimum number of bytes required.
     * @param maxBytes The maximum allowable size of the byte array.
     * @return The original byte array if it is large enough, or a new resized byte array that satisfies the requirements.
     * @throws IllegalArgumentException If the required size exceeds the maximum allowable size.
     */
    private static byte[] ensure(byte[] out, int needed, int maxBytes)
    {
        if(needed > maxBytes)
        {
            throw new IllegalArgumentException("Message larger than " + maxBytes + " bytes");
        }

        if(needed <= out.length)
        {
            return out;
        }

        return Arrays.copyOf(out, (int) Math.clamp(out.length * 2L, (long) needed, maxBytes) & ~7);
    }

    /**
     * Validates the segment table of an unpacked message to ensure structural integrity
     * and consistency with the message's total length.
     *
     * @param unpacked The ByteBuffer containing the unpacked message data. It must include the segment table and its segments.
     * @throws IllegalArgumentException If the message is too short, contains too many segments, has a truncated segment
     *                                  table, or if the total segment sizes do not match the message length.
     */
    private static void checkSegmentTable(ByteBuffer unpacked)
    {
        int length = unpacked.remaining();

        if(length < 8)
        {
            throw new IllegalArgumentException("Message too short");
        }

        long segments = Integer.toUnsignedLong(unpacked.getInt(0)) + 1;

        if(segments > MAX_SEGMENTS)
        {
            throw new IllegalArgumentException("Too many segments");
        }

        long table = (4 + segments * 4 + 7) & ~7L;

        if(table > length)
        {
            throw new IllegalArgumentException("Truncated segment table");
        }

        long total = table;

        for(int i = 0; i < segments; i++)
        {
            total += Integer.toUnsignedLong(unpacked.getInt(4 + i * 4)) * 8;
        }

        if(total != length)
        {
            throw new IllegalArgumentException("Segment table does not match message length");
        }
    }
}
