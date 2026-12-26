package net.nosial.socialbox.objects.updates;

import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.spaces.SpaceProof;

/**
 * A position in one update stream, marking what a client already has of it.
 *
 * @param stream The stream, which is {@code account}, {@code inbox}, {@code sync}, {@code direct}, a space's address,
 *               or an account's address after {@code profile:} or {@code contact:}.
 * @param after The stream position the client holds, null to only learn the stream's current position.
 * @param proof The space proof of a private space's stream, null otherwise.
 * @param pass A reach pass of the account whose profile stream this is, null otherwise.
 */
public record UpdateCursor(String stream, Long after, SpaceProof proof, ReachPass pass)
{
    /**
     * A cursor without a proof or a pass.
     *
     * @param stream The stream.
     * @param after The position, may be null.
     * @return The cursor.
     */
    public static UpdateCursor of(String stream, Long after)
    {
        return new UpdateCursor(stream, after, null, null);
    }
}
