package net.nosial.socialbox.enums.spaces;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum SpacePermission implements NamedEnumInterface
{
    /**
     * A permission this implementation does not know; grants nothing.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Post where posting is limited to administrators (a broadcast), under the administrator's own name.
     */
    POST,

    /**
     * Remove and restore others' posts, comments and messages; lock and unlock posts.
     */
    MODERATE,

    /**
     * Ban and unban accounts, mute and unmute them, for good or until a time.
     */
    BAN,

    /**
     * Pin and unpin posts.
     */
    PIN,

    /**
     * Change the board's settings.
     */
    SETTINGS,

    /**
     * Invite and remove members, withdraw invitations, and (on a private board) rekey and purge.
     */
    MEMBERS,

    /**
     * Make members administrators (or invite administrators), and change or demote administrators who do not hold
     * PROMOTE themselves and hold no permission the promoter lacks, granting at most the permissions the promoter holds
     * (never PROMOTE). Only the owner grants it.
     */
    PROMOTE
}
