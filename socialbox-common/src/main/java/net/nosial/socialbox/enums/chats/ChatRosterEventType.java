package net.nosial.socialbox.enums.chats;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum ChatRosterEventType implements NamedEnumInterface
{
    /**
     * A type this implementation does not know; such an event is ignored.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * The account joined the roster.
     */
    JOIN,

    /**
     * The account left the roster.
     */
    LEAVE
}
