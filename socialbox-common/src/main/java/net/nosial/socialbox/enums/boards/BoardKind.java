package net.nosial.socialbox.enums.boards;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum BoardKind implements NamedEnumInterface
{
    /**
     * A kind this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * An account's own board, named like the account ({@code !alice@coffee.com}); every account has one.
     */
    PERSONAL,

    /**
     * A board created for a community, a discussion or a broadcast ({@code !technology@coffee.com}).
     */
    COMMUNITY,

    /**
     * An invite-only board only its members can read ({@code !<64 hex digits>@coffee.com}).
     */
    PRIVATE
}
