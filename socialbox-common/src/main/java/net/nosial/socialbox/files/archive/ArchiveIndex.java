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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ArchiveIndex
{
    public static final int PROBES = 7;
    public static final int BITS_PER_KEY = 10;

    /**
     * What the index knows of one block.
     *
     * @param offset The block's section offset.
     * @param length The section's payload length.
     * @param count How many records it holds.
     * @param minSeq The lowest sequence number.
     * @param maxSeq The highest.
     * @param minTime The earliest time.
     * @param maxTime The latest time.
     * @param minKey The lowest key.
     * @param maxKey The highest key.
     * @param bloom A Bloom filter of its keys.
     * @param prefixMaxTime The latest time of this block and every block before it in the part.
     */
    public record Block(long offset, long length, int count, long minSeq, long maxSeq, long minTime, long maxTime, String minKey, String maxKey, byte[] bloom, long prefixMaxTime)
    {
        /**
         * Returns whether the block may hold a key.
         *
         * @param key The key.
         * @return False if it surely does not.
         */
        public boolean mayContain(String key)
        {
            return key.compareTo(this.minKey) >= 0 && key.compareTo(this.maxKey) <= 0 && ArchiveIndex.mayContain(this.bloom, key);
        }

        Map<String, Object> encode()
        {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("o", this.offset);
            map.put("l", this.length);
            map.put("c", this.count);
            map.put("s0", this.minSeq);
            map.put("s1", this.maxSeq);
            map.put("t0", this.minTime);
            map.put("t1", this.maxTime);
            map.put("k0", this.minKey);
            map.put("k1", this.maxKey);
            map.put("b", this.bloom);
            return map;
        }

        static Block decode(Map<?, ?> map, long prefixMaxTime)
        {
            long maxTime = number(map.get("t1"));
            return new Block(number(map.get("o")), number(map.get("l")), (int) number(map.get("c")), number(map.get("s0")), number(map.get("s1")),
                    number(map.get("t0")), maxTime, String.valueOf(map.get("k0")), String.valueOf(map.get("k1")),
                    map.get("b") instanceof byte[] bloom ? bloom : new byte[0], Math.max(prefixMaxTime, maxTime));
        }
    }

    /**
     * An immutable view of the entries.
     *
     * @param blocks The entries' array, of which the first {@code size} are valid.
     * @param size How many are valid.
     */
    public record Snapshot(Block[] blocks, int size)
    {
        /**
         * Returns an entry.
         *
         * @param index Its index.
         * @return The entry.
         */
        public Block get(int index)
        {
            if(index < 0 || index >= this.size)
            {
                throw new IndexOutOfBoundsException(index);
            }

            return this.blocks[index];
        }
    }

    private volatile Snapshot snapshot = new Snapshot(new Block[16], 0);

    /**
     * Returns the entries as they are now.
     *
     * @return The snapshot.
     */
    public Snapshot snapshot()
    {
        return this.snapshot;
    }

    /**
     * Adds an entry for a new block; only the part's writer calls it.
     *
     * @param block The entry, its prefix time not yet set.
     * @return The entry as stored.
     */
    synchronized Block add(Block block)
    {
        Snapshot current = this.snapshot;
        long prefix = current.size() == 0 ? Long.MIN_VALUE : current.get(current.size() - 1).prefixMaxTime();
        Block stored = new Block(block.offset(), block.length(), block.count(), block.minSeq(), block.maxSeq(), block.minTime(), block.maxTime(),
                block.minKey(), block.maxKey(), block.bloom(), Math.max(prefix, block.maxTime()));
        Block[] array = current.blocks();
        if(current.size() == array.length)
        {
            array = Arrays.copyOf(array, array.length * 2);
        }

        array[current.size()] = stored;
        // Readers holding the old snapshot never look past its size, so growing in place is safe
        this.snapshot = new Snapshot(array, current.size() + 1);
        return stored;
    }

    /**
     * Encodes a checkpoint of entries.
     *
     * @param previous The previous checkpoint's offset, -1 for none.
     * @param end The offset just past the last section the checkpoint covers.
     * @param nextSeq The part's next sequence number.
     * @param blocks The entries since the previous checkpoint.
     * @return The checkpoint's object.
     */
    static Map<String, Object> checkpoint(long previous, long end, long nextSeq, List<Block> blocks)
    {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("previous", previous);
        map.put("end", end);
        map.put("next_seq", nextSeq);
        List<Map<String, Object>> encoded = new ArrayList<>(blocks.size());
        blocks.forEach(block -> encoded.add(block.encode()));
        map.put("blocks", encoded);
        return map;
    }

    // Bloom filters use ten bits per key and seven probes, so about one block in a hundred is read for nothing. The bit
    // of probe i is (a + i * b) mod m over the filter's m bits, where a and b are the low and high halves of the key's
    // 64-bit FNV-1a hash of its UTF-8 bytes; bit k is (byte k / 8) >> (k mod 8) & 1.

    /**
     * Builds a Bloom filter of keys.
     *
     * @param keys The keys.
     * @return The filter.
     */
    static byte[] bloom(List<String> keys)
    {
        int bits = Math.max(64, keys.size() * BITS_PER_KEY);
        byte[] filter = new byte[(bits + 7) / 8];
        for(String key : keys)
        {
            long hash = hash(key);
            int a = (int) hash;
            int b = (int) (hash >>> 32);
            for(int i = 0; i < PROBES; i++)
            {
                int bit = Math.floorMod(a + i * b, filter.length * 8);
                filter[bit >>> 3] |= (byte) (1 << (bit & 7));
            }
        }

        return filter;
    }

    /**
     * Returns whether a filter may hold a key.
     *
     * @param filter The filter.
     * @param key The key.
     * @return False if it surely does not.
     */
    static boolean mayContain(byte[] filter, String key)
    {
        if(filter == null || filter.length == 0)
        {
            return true;
        }

        long hash = hash(key);
        int a = (int) hash;
        int b = (int) (hash >>> 32);
        for(int i = 0; i < PROBES; i++)
        {
            int bit = Math.floorMod(a + i * b, filter.length * 8);
            if((filter[bit >>> 3] & (1 << (bit & 7))) == 0)
            {
                return false;
            }
        }

        return true;
    }

    /**
     * FNV-1a, 64 bits, of the key's UTF-8 bytes.
     *
     * @param key The key.
     * @return The hash.
     */
    static long hash(String key)
    {
        long hash = 0xcbf29ce484222325L;
        for(byte b : key.getBytes(StandardCharsets.UTF_8))
        {
            hash ^= b & 0xff;
            hash *= 0x100000001b3L;
        }

        return hash;
    }

    /**
     * Converts a numeric archive index value to a long.
     *
     * @param value The value to convert.
     * @return The value as a long.
     * @throws IllegalArgumentException If the value is not a number.
     */
    static long number(Object value)
    {
        if(value instanceof Number number)
        {
            return number.longValue();
        }

        throw new IllegalArgumentException("Malformed archive index");
    }
}
