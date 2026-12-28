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

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.transparency.TransparencyHead;
import net.nosial.socialbox.objects.transparency.TransparencyProof;

import java.util.Arrays;

public final class Transparency
{
    /**
     * Returns an account's key in its domain's map.
     *
     * @param address The account.
     * @return {@code H(label || str(address))}.
     */
    public static byte[] key(PeerAddress address)
    {
        return Cryptography.hash(LpWriter.label(DomainLabel.TRANSPARENCY_KEY).str(address).toByteArray());
    }

    /**
     * Returns the map value of an account log head.
     *
     * @param seq The head's seq, -1 for a closed account.
     * @param hash The head's hash.
     * @return {@code H(label || int(seq) || lp(hash))}.
     */
    public static byte[] value(long seq, byte[] hash)
    {
        return Cryptography.hash(LpWriter.label(DomainLabel.TRANSPARENCY_VALUE).integer(seq).lp(hash).toByteArray());
    }

    /**
     * Returns the history leaf hash of a map root.
     *
     * @param index The map's place in the history.
     * @param mapRoot The map root.
     * @return The leaf hash.
     */
    public static byte[] epochLeaf(long index, byte[] mapRoot)
    {
        return MerkleLog.leafHash(LpWriter.label(DomainLabel.TRANSPARENCY_EPOCH).integer(index).lp(mapRoot).toByteArray());
    }

    /**
     * Checks a proof. The head must be well formed and signed by its domain's key, the account's value must be under
     * the map root, the map root must be the history's last leaf, and the history must extend the one last seen.
     *
     * @param proof The proof.
     * @param address The account.
     * @param knownSize The history size last seen of this domain, 0 for none.
     * @param knownRoot The history root last seen, null for none.
     * @return True if every check holds; the caller still checks the host key is one of the domain's.
     */
    public static boolean verify(TransparencyProof proof, PeerAddress address, long knownSize, byte[] knownRoot)
    {
        TransparencyHead head = proof == null ? null : proof.head();
        if(head == null || !head.verifySignature() || !address.domain().equals(head.domain()) || proof.hash() == null)
        {
            return false;
        }

        if(!SparseMerkleMap.verify(head.mapRoot(), key(address), value(proof.seq(), proof.hash()), proof.map()))
        {
            return false;
        }

        if(!MerkleLog.verifyInclusion(epochLeaf(head.size() - 1, head.mapRoot()), head.size() - 1, head.size(), head.historyRoot(), proof.history()))
        {
            return false;
        }

        if(knownSize <= 0 || knownRoot == null)
        {
            return true;
        }

        return knownSize <= head.size() && (knownSize == head.size() ? Arrays.equals(knownRoot, head.historyRoot()) :
                MerkleLog.verifyConsistency(knownSize, head.size(), knownRoot, head.historyRoot(), proof.consistency()));
    }

    /**
     * Checks an override receipt, the proof of the new head that the account's home server made when it took an override. The caller
     * still checks that the host key is one of the domain's.
     *
     * @param receipt The receipt.
     * @param state The verified log.
     * @param start The seq at which the overriding branch starts.
     * @param latest The latest time (ms) at which the override was in time.
     * @return True if the domain that was the account's home before the branch had an entry of the branch by then.
     */
    public static boolean verifyReceipt(TransparencyProof receipt, AccountState state, long start, long latest)
    {
        PeerAddress home = state.getAddressAt(start - 1);
        return receipt != null && receipt.head() != null && home != null && receipt.seq() >= start && state.extendsHead(receipt.seq(), receipt.hash()) &&
                receipt.head().time() <= latest && verify(receipt, home, 0, null);
    }

    /**
     * Returns whether the times of two heads of one domain fit their sizes, since a history only grows.
     *
     * @param one A head.
     * @param other Another head of the same domain.
     * @return False if the smaller history has the later time, which proves that one of them was dated wrong.
     */
    public static boolean isOrdered(TransparencyHead one, TransparencyHead other)
    {
        return one.size() == other.size() || (one.size() < other.size() ? one.time() <= other.time() : other.time() <= one.time());
    }
}
