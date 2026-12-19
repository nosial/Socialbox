package net.nosial.socialbox.enums.boards;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum BoardItemType implements NamedEnumInterface
{
    /**
     * A type this implementation does not know; such an item is refused.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Starts a thread.
     */
    POST,

    /**
     * Answers a post or a comment.
     */
    COMMENT,

    /**
     * Replaces the content of the author's own post or comment.
     */
    EDIT,

    /**
     * Deletes the author's own post or comment.
     */
    DELETE
}
