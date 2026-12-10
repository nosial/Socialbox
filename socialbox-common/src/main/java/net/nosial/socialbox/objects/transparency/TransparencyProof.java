package net.nosial.socialbox.objects.transparency;

import java.util.List;

/**
 * What a domain answers when asked where an account stands in its transparency log. the signed
 * head, the account's log head as the map holds it with its map proof, the proof that the map is the history's last,
 * and the proof that the history extends the one the asker last saw.
 *
 * @param head The signed head.
 * @param seq The account log's seq as the map holds it, -1 if the account is closed.
 * @param hash The account log's head hash as the map holds it.
 * @param map The map proof (siblings from the root down).
 * @param history The inclusion proof of the map root as the history's last leaf.
 * @param consistency The consistency proof from the size the asker named, empty if it named none.
 */
public record TransparencyProof(TransparencyHead head, long seq, byte[] hash, List<byte[]> map, List<byte[]> history, List<byte[]> consistency)
{
    /**
     * Normalizes the lists.
     */
    public TransparencyProof
    {
        map = map == null ? List.of() : List.copyOf(map);
        history = history == null ? List.of() : List.copyOf(history);
        consistency = consistency == null ? List.of() : List.copyOf(consistency);
    }
}
