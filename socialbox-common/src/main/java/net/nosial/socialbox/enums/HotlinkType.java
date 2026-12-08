package net.nosial.socialbox.enums;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum HotlinkType implements NamedEnumInterface
{
    /**
     * A type of a newer protocol minor; shown as unsupported.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * An account, {@code alice@coffee.com}.
     */
    ACCOUNT,

    /**
     * A board, {@code !technology@coffee.com}.
     */
    BOARD,

    /**
     * A group chat, {@code #lounge@teapot.com}.
     */
    CHAT,

    /**
     * A board's post or comment, or a group chat's message, {@code !technology@coffee.com#<uuid>}.
     */
    ITEM,

    /**
     * A file of an account or of a space's container, {@code alice@coffee.com/<uuid>}.
     */
    FILE
}
