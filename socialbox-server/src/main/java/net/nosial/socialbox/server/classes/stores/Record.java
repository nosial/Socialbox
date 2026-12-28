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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32C;

/**
 * One mutation of the store. The journal and the snapshot write it as
 * {@code u32 length || u32 crc32c || u8 op || str collection || str owner || str key || i64 seq || i64 time || value},
 * where a value is {@code u8 0} (none), {@code u8 1 || u32 length || bytes} (inline) or
 * {@code u8 2 || u32 segment || i64 offset || u32 length} (in a segment file). The CRC covers everything after it,
 * so a torn tail is recognized and dropped.
 *
 * @param op The operation.
 * @param collection The collection's name.
 * @param owner The owner within the collection (an account, a space, a domain), empty for none.
 * @param key The key within the owner, empty for none.
 * @param seq A sequence number (streams), or 0.
 * @param time A time, which is the expiry (maps), not-before (queues), the floor (stream states), or 0.
 * @param value The value, may be null.
 */
record Record(Op op, String collection, String owner, String key, long seq, long time, Value value)
{
    /**
     * The operations.
     */
    enum Op
    {
        /**
         * Sets a map entry ({@code key}, {@code value}, expiry in {@code time}).
         */
        PUT,

        /**
         * Removes a map entry.
         */
        DELETE,

        /**
         * Appends to (or replaces the keyed entry of) a stream, using {@code owner}, {@code key}, {@code seq} and
         * {@code value}.
         */
        APPEND,

        /**
         * Removes one stream entry by {@code seq}.
         */
        REMOVE,

        /**
         * Sets a stream owner's state, with the next sequence number in {@code seq} and the floor in {@code time}.
         */
        STATE,

        /**
         * Enqueues or updates a queue item ({@code key}, {@code value}, not-before in {@code time}).
         */
        ENQUEUE,

        /**
         * Moves a queue item's not-before ({@code key}, {@code time}).
         */
        RESCHEDULE,

        /**
         * Removes a queue item.
         */
        DEQUEUE,

        /**
         * Drops a whole owner from a stream or queue.
         */
        DROP,

        /**
         * Several records applied as one. The inline value holds their frames. Written whole or not at all, so changes
         * that must not tear (a delivery and its result) are replayed together or not at all.
         */
        BATCH,

        /**
         * The header of a snapshot, holding the journal generation it covers up to in {@code seq}. Recovery replays the
         * journals from that generation on.
         */
        META
    }

    /**
     * Encodes the record with its length and checksum.
     *
     * @return The bytes.
     */
    byte[] encode()
    {
        try
        {
            ByteArrayOutputStream body = new ByteArrayOutputStream(64 + (this.value instanceof Value.Inline inline ? inline.bytes().length : 0));
            DataOutputStream out = new DataOutputStream(body);
            out.writeByte(this.op.ordinal());
            writeString(out, this.collection);
            writeString(out, this.owner);
            writeString(out, this.key);
            out.writeLong(this.seq);
            out.writeLong(this.time);
            switch(this.value)
            {
                case null -> out.writeByte(0);
                case Value.Inline inline ->
                {
                    out.writeByte(1);
                    out.writeInt(inline.bytes().length);
                    out.write(inline.bytes());
                }
                case Value.Spilled spilled ->
                {
                    out.writeByte(2);
                    out.writeInt(spilled.segment());
                    out.writeLong(spilled.offset());
                    out.writeInt(spilled.length());
                }
            }

            byte[] payload = body.toByteArray();
            CRC32C crc = new CRC32C();
            crc.update(payload);
            ByteArrayOutputStream framed = new ByteArrayOutputStream(payload.length + 8);
            DataOutputStream frame = new DataOutputStream(framed);
            frame.writeInt(payload.length);
            frame.writeInt((int) crc.getValue());
            frame.write(payload);
            return framed.toByteArray();
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Reads the next record.
     *
     * @param in The input.
     * @return The record, or null at a clean end, a torn tail or a checksum mismatch.
     * @throws IOException If reading fails.
     */
    static Record read(DataInputStream in) throws IOException
    {
        int length;
        try
        {
            length = in.readInt();
        }
        catch(EOFException e)
        {
            return null;
        }

        if(length <= 0 || length > 256 * 1024 * 1024)
        {
            return null;
        }

        int expected;
        byte[] payload = new byte[length];
        try
        {
            expected = in.readInt();
            in.readFully(payload);
        }
        catch(EOFException e)
        {
            return null;
        }

        CRC32C crc = new CRC32C();
        crc.update(payload);
        if((int) crc.getValue() != expected)
        {
            return null;
        }

        DataInputStream body = new DataInputStream(new ByteArrayInputStream(payload));
        Op op = Op.values()[body.readUnsignedByte()];
        String collection = readString(body);
        String owner = readString(body);
        String key = readString(body);
        long seq = body.readLong();
        long time = body.readLong();
        Value value = switch(body.readUnsignedByte())
        {
            case 1 ->
            {
                byte[] bytes = new byte[body.readInt()];
                body.readFully(bytes);
                yield new Value.Inline(bytes);
            }
            case 2 -> new Value.Spilled(body.readInt(), body.readLong(), body.readInt());
            default -> null;
        };

        return new Record(op, collection, owner, key, seq, time, value);
    }

    /**
     * Builds a batch of encoded records.
     *
     * @param frames The encoded records, in order.
     * @return The batch record.
     */
    static Record batch(List<byte[]> frames)
    {
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        frames.forEach(frame -> joined.write(frame, 0, frame.length));
        return new Record(Op.BATCH, "", "", "", frames.size(), 0, new Value.Inline(joined.toByteArray()));
    }

    /**
     * Returns the records of a batch.
     *
     * @return The records, in order.
     * @throws IOException If the batch is malformed.
     */
    List<Record> unbatch() throws IOException
    {
        List<Record> records = new ArrayList<>();
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(((Value.Inline) this.value).bytes()));
        Record next;
        while((next = read(in)) != null)
        {
            records.add(next);
        }

        if(records.size() != this.seq)
        {
            throw new IOException("A store batch holds " + records.size() + " records, not " + this.seq);
        }

        return records;
    }

    /**
     * Returns the encoded size of the record's frame.
     *
     * @param encoded The encoded record.
     * @return The size.
     */
    static int size(byte[] encoded)
    {
        return encoded.length;
    }

    /**
     * Writes a string with its length, null as an empty one.
     *
     * @param out The stream.
     * @param value The string, may be null.
     * @throws IOException If writing fails.
     */
    private static void writeString(DataOutputStream out, String value) throws IOException
    {
        byte[] bytes = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    /**
     * Reads a string with its length.
     *
     * @param in The stream.
     * @return The string.
     * @throws IOException If reading fails.
     */
    private static String readString(DataInputStream in) throws IOException
    {
        byte[] bytes = new byte[in.readInt()];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
