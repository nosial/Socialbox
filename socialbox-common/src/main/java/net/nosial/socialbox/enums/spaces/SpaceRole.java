package net.nosial.socialbox.enums.spaces;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum SpaceRole implements NamedEnumInterface
{
    /**
     * No role. a reader, and a writer where the space lets everyone write. Unknown roles count as this.
     */
    @JsonEnumDefaultValue
    VISITOR,

    /**
     * The board's one owner. every permission; it hands the board on with transfer, and manages administrators.
     */
    OWNER,

    /**
     * Administers the board with the permissions an owner gave.
     */
    ADMIN,

    /**
     * A member of the board.
     */
    MEMBER,

    /**
     * Banned. may not write.
     */
    BANNED
}
