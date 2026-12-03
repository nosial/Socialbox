package net.nosial.socialbox.enums.chats;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum ChatType implements NamedEnumInterface
{
    /**
     * A type this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * An end-to-end encrypted chat between two accounts, kept by each one's own server until its devices stored it.
     */
    DIRECT,

    /**
     * A public group chat ({@code #name@domain}) its origin hosts and can read.
     */
    PUBLIC,

    /**
     * A private group chat ({@code #<sha256>@domain}), end-to-end encrypted; its origin is blind.
     */
    PRIVATE
}
