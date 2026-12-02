package net.nosial.socialbox.enums.boards;

import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum BoardMode implements NamedEnumInterface
{
    /**
     * Everyone who is not banned starts posts, comments and votes (posting {@code everyone}; on a private board also
     * {@code members}).
     */
    DISCUSSION,

    /**
     * Only the owner and its administrators start posts (posting {@code owners} or {@code admins}); comments and votes
     * stay on unless the board turns them off.
     */
    BROADCAST;

    /**
     * Returns the mode a posting setting puts a board in.
     *
     * @param posting Who may start posts.
     * @return The mode.
     */
    public static BoardMode of(SpacePosting posting)
    {
        return posting == SpacePosting.EVERYONE || posting == SpacePosting.MEMBERS ? DISCUSSION : BROADCAST;
    }
}
