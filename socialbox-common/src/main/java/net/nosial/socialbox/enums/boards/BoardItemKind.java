package net.nosial.socialbox.enums.boards;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum BoardItemKind implements NamedEnumInterface
{
    /**
     * A kind this implementation does not know; such an item is refused.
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
    DELETE,

    /**
     * A file of the board's library: one file of the board's container with an optional title and text. Whoever may
     * post adds files while the board takes media; authors delete their own, moderators remove them.
     */
    FILE
}
