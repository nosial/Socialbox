package net.nosial.socialbox.objects.updates;

import net.nosial.socialbox.objects.spaces.SpaceProof;

/**
 * A position in one update stream (section 15), marking what a client already has of it.
 *
 * @param stream The stream, which is {@code account}, {@code inbox}, {@code sync}, {@code direct}, or a space's address.
 * @param after The stream position the client holds, null to only learn the stream's current position.
 * @param proof The space proof of a private space's stream, null otherwise.
 */
public record UpdateCursor(String stream, Long after, SpaceProof proof)
{
    /**
     * A cursor without a proof.
     *
     * @param stream The stream.
     * @param after The position, may be null.
     * @return The cursor.
     */
    public static UpdateCursor of(String stream, Long after)
    {
        return new UpdateCursor(stream, after, null);
    }
}
