package net.nosial.socialbox.enums.chats;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum ChatEntityType implements NamedEnumInterface
{
    /**
     * A formatting this implementation does not know; shown as plain text.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Bold text.
     */
    BOLD,

    /**
     * Italic text.
     */
    ITALIC,

    /**
     * Inline code.
     */
    CODE,

    /**
     * A block of preformatted text.
     */
    PRE,

    /**
     * A link, with its URL.
     */
    LINK,

    /**
     * A mention of an account.
     */
    MENTION,

    /**
     * A bot command: the span reads {@code /name} or {@code /name:bot@domain}; the entity's mention names the bot it
     * is addressed to, or none for every bot of the chat.
     */
    COMMAND
}
