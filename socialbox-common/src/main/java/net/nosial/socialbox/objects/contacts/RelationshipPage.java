package net.nosial.socialbox.objects.contacts;

import java.util.List;

/**
 * A page of an account's own block list or grant revocation list, as only the account may read it.
 *
 * @param salt The key the account's server blinds blocked addresses with, for the block list; null for revocations.
 * @param entries The entries after the requested position, oldest first.
 * @param more Whether more follow.
 */
public record RelationshipPage(byte[] salt, List<RelationshipEntry> entries, boolean more)
{
    /**
     * Normalizes the list.
     */
    public RelationshipPage
    {
        entries = entries == null ? List.of() : List.copyOf(entries);
    }
}
