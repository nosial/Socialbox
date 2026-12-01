package net.nosial.socialbox.enums.spaces;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * Who may start posts in a space.
 */
public enum SpacePosting implements NamedEnumInterface
{
    /**
     * Owners only (unknown values count as this).
     */
    @JsonEnumDefaultValue
    OWNERS,

    /**
     * Owners and administrators with the POST permission (a broadcast).
     */
    ADMINS,

    /**
     * Members, administrators and owners.
     */
    MEMBERS,

    /**
     * Anyone who is not banned.
     */
    EVERYONE
}
