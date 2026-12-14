package net.nosial.socialbox.enums.chats;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum ChatMessageType implements NamedEnumInterface
{
    /**
     * A type this implementation does not know; such a message is ignored.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * A new message, with content.
     */
    MESSAGE,

    /**
     * Replaces the content of the author's own message (the target).
     */
    EDIT,

    /**
     * Deletes the author's own message (the target) for everyone.
     */
    DELETE,

    /**
     * Sets (or, with an empty reaction, withdraws) the author's reaction to a message (the target).
     */
    REACTION,

    /**
     * Marks every message up to the target as read by the author (direct chats only).
     */
    READ,

    /**
     * Accepts a direct chat invitation: the chat starts.
     */
    JOIN,

    /**
     * Moves a direct chat to a new key, carried in the content (direct chats only).
     */
    REKEY,

    /**
     * Records a direct call once it ended, carried in the content (direct chats only).
     */
    CALL
}
