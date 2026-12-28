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

package net.nosial.socialbox.classes.cryptography;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

public final class SparseMerkleMap
{
    public static final int KEY_LENGTH = 32;
    private static final byte[] EMPTY = new byte[32];
    private final NavigableMap<byte[], byte[]> entries = new TreeMap<>(Arrays::compareUnsigned);
    private final Map<String, byte[]> cache = new HashMap<>();

    /**
     * Sets a key's value.
     *
     * @param key The key, 32 bytes.
     * @param value The value hash, 32 bytes.
     */
    public void put(byte[] key, byte[] value)
    {
        if(key.length != KEY_LENGTH || value.length != 32)
        {
            throw new IllegalArgumentException("Keys and values are 32 bytes");
        }

        this.entries.put(key.clone(), value.clone());
        for(int depth = 0; this.count(key, depth) > 1; depth++)
        {
            this.cache.remove(cacheKey(key, depth));
        }
    }

    /**
     * Removes a key, so its leaf is empty again.
     *
     * @param key The key, 32 bytes.
     * @return True if it was present.
     */
    public boolean remove(byte[] key)
    {
        if(key.length != KEY_LENGTH || !this.entries.containsKey(key))
        {
            return false;
        }

        for(int depth = 0; this.count(key, depth) > 1; depth++)
        {
            this.cache.remove(cacheKey(key, depth));
        }

        this.entries.remove(key);
        return true;
    }

    /**
     * Returns a key's value.
     *
     * @param key The key.
     * @return The value hash, null if absent.
     */
    public byte[] get(byte[] key)
    {
        byte[] value = this.entries.get(key);
        return value == null ? null : value.clone();
    }

    /**
     * Returns the number of entries.
     *
     * @return The size.
     */
    public int size()
    {
        return this.entries.size();
    }

    /**
     * Returns the root.
     *
     * @return The root, 32 zero bytes for an empty map.
     */
    public byte[] root()
    {
        return this.hash(new byte[KEY_LENGTH], 0).clone();
    }

    /**
     * Returns the proof of a key's value.
     *
     * @param key The key, which must be present.
     * @return The siblings from the root down to the key's leaf.
     * @throws IllegalArgumentException If the key is absent.
     */
    public List<byte[]> prove(byte[] key)
    {
        if(!this.entries.containsKey(key))
        {
            throw new IllegalArgumentException("The key is absent");
        }

        List<byte[]> siblings = new ArrayList<>();
        for(int depth = 0; this.count(key, depth) > 1; depth++)
        {
            siblings.add(this.hash(flip(key, depth), depth + 1).clone());
        }

        return siblings;
    }

    /**
     * Verifies that a key has a value under a root.
     *
     * @param root The root.
     * @param key The key.
     * @param value The value hash.
     * @param siblings The proof.
     * @return True if the key has the value.
     */
    public static boolean verify(byte[] root, byte[] key, byte[] value, List<byte[]> siblings)
    {
        if(root == null || key == null || key.length != KEY_LENGTH || value == null || value.length != 32 || siblings == null ||
                siblings.size() > 256)
        {
            return false;
        }

        byte[] hash = leaf(key, value);
        for(int depth = siblings.size() - 1; depth >= 0; depth--)
        {
            byte[] sibling = siblings.get(depth);
            if(sibling == null || sibling.length != 32)
            {
                return false;
            }

            hash = bit(key, depth) == 0 ? node(hash, sibling) : node(sibling, hash);
        }

        return Arrays.equals(hash, root);
    }

    /**
     * Computes the Merkle hash for the subtree identified by the given key prefix
     * at the specified depth.
     *
     * @param prefix The key prefix identifying the subtree.
     * @param depth The bit depth of the subtree.
     * @return The subtree hash, an empty hash for an empty subtree, a leaf hash for a single entry, or a node hash for multiple entries.
     */
    private byte[] hash(byte[] prefix, int depth)
    {
        NavigableMap<byte[], byte[]> range = this.range(prefix, depth);
        if(range.isEmpty())
        {
            return EMPTY;
        }

        if(Arrays.equals(range.firstKey(), range.lastKey()))
        {
            return leaf(range.firstKey(), range.firstEntry().getValue());
        }

        String cacheKey = cacheKey(prefix, depth);
        byte[] cached = this.cache.get(cacheKey);
        if(cached != null)
        {
            return cached;
        }

        byte[] left = this.hash(withBit(prefix, depth, 0), depth + 1);
        byte[] right = this.hash(withBit(prefix, depth, 1), depth + 1);
        byte[] value = node(left, right);
        this.cache.put(cacheKey, value);
        return value;
    }

    /**
     * Counts the entries in the subtree identified by the given key prefix at the specified depth,
     * capped at two.
     *
     * @param key The key prefix identifying the subtree.
     * @param depth The bit depth of the subtree.
     * @return Zero for an empty subtree, one for a subtree containing a single entry, or two for a subtree containing multiple entries.
     */
    private int count(byte[] key, int depth)
    {
        NavigableMap<byte[], byte[]> range = this.range(key, depth);
        return range.isEmpty() ? 0 : Arrays.equals(range.firstKey(), range.lastKey()) ? 1 : 2;
    }

    /**
     * Returns the entries in the subtree identified by the given key prefix at the specified depth.
     *
     * @param prefix The key prefix identifying the subtree.
     * @param depth The bit depth of the subtree.
     * @return A view of the entries whose keys match the prefix up to the specified depth.
     */
    private NavigableMap<byte[], byte[]> range(byte[] prefix, int depth)
    {
        return this.entries.subMap(masked(prefix, depth, 0), true, masked(prefix, depth, 0xFF), true);
    }

    /**
     * Creates a cache key for the subtree identified by the given key prefix at the specified depth.
     *
     * @param key The key whose prefix identifies the subtree.
     * @param depth The bit depth of the subtree.
     * @return The depth and the normalized key prefix, one Latin-1 character per byte.
     */
    private static String cacheKey(byte[] key, int depth)
    {
        return (char) depth + new String(masked(key, depth, 0), StandardCharsets.ISO_8859_1);
    }

    /**
     * Returns a copy of the key whose bits from the specified depth on are all cleared or all set.
     *
     * @param key The key bytes to copy and modify.
     * @param depth The number of leading bits to keep.
     * @param fill The byte the remaining bits are taken from, 0 or 0xFF.
     * @return The masked copy.
     */
    private static byte[] masked(byte[] key, int depth, int fill)
    {
        byte[] copy = key.clone();
        int index = depth / 8;
        if(index < copy.length)
        {
            int rest = 0xFF >>> (depth % 8);
            copy[index] = (byte) ((copy[index] & ~rest) | (fill & rest));
            Arrays.fill(copy, index + 1, copy.length, (byte) fill);
        }

        return copy;
    }

    /**
     * Returns the bit at the specified zero-based index in the key, using most-significant-bit first order within each byte.
     *
     * @param key The key bytes.
     * @param index The zero-based bit index.
     * @return The bit value, either zero or one.
     */
    private static int bit(byte[] key, int index)
    {
        return (key[index / 8] >> (7 - index % 8)) & 1;
    }

    /**
     * Returns a copy of the key with the bit at the specified zero-based index set to the given value,
     * using most-significant-bit first order within each byte.
     *
     * @param key The key bytes to copy and modify.
     * @param index The zero-based bit index to set.
     * @param value The bit value to apply; zero clears the bit, any nonzero value sets it.
     * @return A copy of the key with the specified bit updated.
     */
    private static byte[] withBit(byte[] key, int index, int value)
    {
        byte[] copy = key.clone();
        if(value == 0)
        {
            copy[index / 8] &= (byte) ~(0x80 >>> (index % 8));
        }
        else
        {
            copy[index / 8] |= (byte) (0x80 >>> (index % 8));
        }

        return copy;
    }

    /**
     * Returns a copy of the key with the bit at the specified zero-based index inverted,
     * using most-significant-bit first order within each byte.
     *
     * @param key The key bytes to copy and modify.
     * @param index The zero-based bit index to flip.
     * @return A copy of the key with the specified bit inverted.
     */
    private static byte[] flip(byte[] key, int index)
    {
        return withBit(key, index, 1 - bit(key, index));
    }

    /**
     * Computes the Merkle leaf hash for the specified key and value.
     *
     * @param key The key bytes to include in the leaf hash.
     * @param value The value bytes to include in the leaf hash.
     * @return The hash of the leaf prefix byte followed by the key and value bytes.
     */
    private static byte[] leaf(byte[] key, byte[] value)
    {
        byte[] input = new byte[1 + key.length + value.length];
        System.arraycopy(key, 0, input, 1, key.length);
        System.arraycopy(value, 0, input, 1 + key.length, value.length);
        return Cryptography.hash(input);
    }

    /**
     * Computes the Merkle internal node hash for the specified child hashes.
     *
     * @param left The left child hash.
     * @param right The right child hash.
     * @return The hash of the node prefix byte followed by the left and right child hashes.
     */
    private static byte[] node(byte[] left, byte[] right)
    {
        byte[] input = new byte[1 + left.length + right.length];
        input[0] = 1;
        System.arraycopy(left, 0, input, 1, left.length);
        System.arraycopy(right, 0, input, 1 + left.length, right.length);
        return Cryptography.hash(input);
    }
}
