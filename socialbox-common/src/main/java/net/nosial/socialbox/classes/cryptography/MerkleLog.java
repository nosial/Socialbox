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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MerkleLog
{
    private static final byte[] EMPTY = Cryptography.hash(new byte[0]);
    private final List<byte[]> leaves = new ArrayList<>();
    private final Map<Long, byte[]> complete = new HashMap<>();

    /**
     * Returns the leaf hash of data.
     *
     * @param data The leaf's data.
     * @return {@code H(0x00 || data)}.
     */
    public static byte[] leafHash(byte[] data)
    {
        byte[] input = new byte[data.length + 1];
        System.arraycopy(data, 0, input, 1, data.length);
        return Cryptography.hash(input);
    }

    /**
     * Returns the hash of an internal Merkle tree node.
     *
     * @param left The left child hash.
     * @param right The right child hash.
     * @return {@code H(0x01 || left || right)}.
     */
    private static byte[] node(byte[] left, byte[] right)
    {
        byte[] input = new byte[1 + left.length + right.length];
        input[0] = 1;
        System.arraycopy(left, 0, input, 1, left.length);
        System.arraycopy(right, 0, input, 1 + left.length, right.length);
        return Cryptography.hash(input);
    }

    /**
     * Appends a leaf.
     *
     * @param leafHash The leaf hash.
     * @return The leaf's index.
     */
    public long append(byte[] leafHash)
    {
        this.leaves.add(leafHash.clone());
        return this.leaves.size() - 1;
    }

    /**
     * Returns the number of leaves.
     *
     * @return The size.
     */
    public long size()
    {
        return this.leaves.size();
    }

    /**
     * Returns the root of the tree of the first leaves.
     *
     * @param size How many leaves, at most {@link #size()}.
     * @return The root, the hash of nothing for an empty tree.
     */
    public byte[] root(long size)
    {
        return size == 0 ? EMPTY.clone() : this.hash(0, size);
    }

    /**
     * Returns the Merkle tree hash for the leaves in the specified half-open range.
     *
     * @param start The inclusive index of the first leaf.
     * @param end The exclusive index after the last leaf.
     * @return The hash of the subtree covering the specified leaf range.
     */
    private byte[] hash(long start, long end)
    {
        long n = end - start;
        if(n == 1)
        {
            return this.leaves.get((int) start);
        }

        boolean perfect = Long.bitCount(n) == 1;
        long key = start * 64 + Long.numberOfTrailingZeros(n);
        if(perfect)
        {
            byte[] cached = this.complete.get(key);
            if(cached != null)
            {
                return cached;
            }
        }

        long k = Long.highestOneBit(n - 1);
        byte[] value = node(this.hash(start, start + k), this.hash(start + k, end));
        if(perfect)
        {
            this.complete.put(key, value);
        }

        return value;
    }

    /**
     * Returns the inclusion proof of a leaf in the tree of a size.
     *
     * @param index The leaf.
     * @param size The tree's size, greater than the index.
     * @return The audit path, from the leaf up.
     */
    public List<byte[]> inclusion(long index, long size)
    {
        List<byte[]> path = new ArrayList<>();
        this.path(index, 0, size, path);
        return path;
    }

    /**
     * Appends the inclusion proof hashes for the leaf at the specified index within the
     * half-open leaf range.
     *
     * @param index The index of the leaf whose path is being built.
     * @param start The inclusive index of the first leaf in the current range.
     * @param end The exclusive index after the last leaf in the current range.
     * @param out The list to which sibling subtree hashes are appended, from the leaf up.
     */
    private void path(long index, long start, long end, List<byte[]> out)
    {
        long n = end - start;
        if(n <= 1)
        {
            return;
        }

        long k = Long.highestOneBit(n - 1);
        if(index - start < k)
        {
            this.path(index, start, start + k, out);
            out.add(this.hash(start + k, end));
        }
        else
        {
            this.path(index, start + k, end, out);
            out.add(this.hash(start, start + k));
        }
    }

    /**
     * Returns the consistency proof that the tree of one size is a prefix of the tree of a larger one.
     *
     * @param from The smaller size, at least 1.
     * @param to The larger size.
     * @return The proof.
     */
    public List<byte[]> consistency(long from, long to)
    {
        List<byte[]> proof = new ArrayList<>();
        if(from > 0 && from < to)
        {
            this.subproof(from, 0, to, true, proof);
        }

        return proof;
    }

    /**
     * Appends the hashes for a consistency subproof showing that the first {@code m}
     * leaves of the specified half-open range form a prefix of the range's Merkle tree.
     *
     * @param m The number of prefix leaves in the current range to prove.
     * @param start The inclusive index of the first leaf in the current range.
     * @param end The exclusive index after the last leaf in the current range.
     * @param whole Whether the current range represents the whole tree whose root is already known, causing its hash to be omitted when {@code m == end - start}.
     * @param out The list to which proof hashes are appended in verification order.
     */
    private void subproof(long m, long start, long end, boolean whole, List<byte[]> out)
    {
        long n = end - start;
        if(m == n)
        {
            if(!whole)
            {
                out.add(this.hash(start, end));
            }

            return;
        }

        long k = Long.highestOneBit(n - 1);
        if(m <= k)
        {
            this.subproof(m, start, start + k, whole, out);
            out.add(this.hash(start + k, end));
        }
        else
        {
            this.subproof(m - k, start + k, end, false, out);
            out.add(this.hash(start, start + k));
        }
    }

    /**
     * Verifies an inclusion proof (RFC 9162 section 2.1.3.2).
     *
     * @param leafHash The leaf hash.
     * @param index The leaf's index.
     * @param size The tree's size.
     * @param root The tree's root.
     * @param path The audit path.
     * @return True if the leaf is in the tree.
     */
    public static boolean verifyInclusion(byte[] leafHash, long index, long size, byte[] root, List<byte[]> path)
    {
        if(index < 0 || index >= size || path == null)
        {
            return false;
        }

        long fn = index;
        long sn = size - 1;
        byte[] r = leafHash;
        for(byte[] p : path)
        {
            if(sn == 0)
            {
                return false;
            }

            if((fn & 1) == 1 || fn == sn)
            {
                r = node(p, r);
                if((fn & 1) == 0)
                {
                    do
                    {
                        fn >>= 1;
                        sn >>= 1;
                    }
                    while((fn & 1) == 0 && fn != 0);
                }
            }
            else
            {
                r = node(r, p);
            }

            fn >>= 1;
            sn >>= 1;
        }

        return sn == 0 && Arrays.equals(r, root);
    }

    /**
     * Verifies a consistency proof (RFC 9162 section 2.1.4.2).
     *
     * @param from The smaller size.
     * @param to The larger size.
     * @param fromRoot The smaller tree's root.
     * @param toRoot The larger tree's root.
     * @param proof The proof.
     * @return True if the smaller tree is a prefix of the larger.
     */
    public static boolean verifyConsistency(long from, long to, byte[] fromRoot, byte[] toRoot, List<byte[]> proof)
    {
        if(from > to || proof == null)
        {
            return false;
        }

        if(from == to)
        {
            return proof.isEmpty() && Arrays.equals(fromRoot, toRoot);
        }

        if(from == 0)
        {
            return proof.isEmpty();
        }

        List<byte[]> path = new ArrayList<>(proof);
        if(Long.bitCount(from) == 1)
        {
            path.addFirst(fromRoot);
        }

        if(path.isEmpty())
        {
            return false;
        }

        long fn = from - 1;
        long sn = to - 1;
        while((fn & 1) == 1)
        {
            fn >>= 1;
            sn >>= 1;
        }

        byte[] fr = path.getFirst();
        byte[] sr = path.getFirst();
        for(byte[] c : path.subList(1, path.size()))
        {
            if(sn == 0)
            {
                return false;
            }

            if((fn & 1) == 1 || fn == sn)
            {
                fr = node(c, fr);
                sr = node(c, sr);
                if((fn & 1) == 0)
                {
                    do
                    {
                        fn >>= 1;
                        sn >>= 1;
                    }
                    while((fn & 1) == 0 && fn != 0);
                }
            }
            else
            {
                sr = node(sr, c);
            }

            fn >>= 1;
            sn >>= 1;
        }

        return sn == 0 && Arrays.equals(fr, fromRoot) && Arrays.equals(sr, toRoot);
    }
}
