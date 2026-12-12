package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.transparency.TransparencyHead;
import net.nosial.socialbox.objects.transparency.TransparencyProof;

import java.util.Arrays;

public final class Transparency
{
    private Transparency()
    {
    }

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
}
