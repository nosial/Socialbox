package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.enums.contacts.GrantStatus;

import java.util.List;

/**
 * What a user lets a bot do, by the trust grant the user handed it.
 *
 * @param status Whether the grant holds, null if the bot has none.
 * @param scopes The scopes of a grant that holds, empty otherwise.
 * @param expires When the grant lapses (ms), 0 for never and without a grant.
 * @param missing The scopes the bot asks for that the user has not given.
 */
public record PeerAccess(GrantStatus status, List<String> scopes, long expires, List<String> missing)
{
    /**
     * Copies the lists.
     */
    public PeerAccess
    {
        scopes = List.copyOf(scopes);
        missing = List.copyOf(missing);
    }
}
