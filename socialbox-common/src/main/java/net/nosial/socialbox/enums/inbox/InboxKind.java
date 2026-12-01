package net.nosial.socialbox.enums.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum InboxKind implements NamedEnumInterface
{
    /**
     * A kind this implementation does not know. Servers refuse deliveries of unknown kinds.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Regular mail written by a person.
     */
    MESSAGE,

    /**
     * Things shared without a mail body ({@code inbox.share}): files, media, contacts, spaces.
     */
    SHARE,

    /**
     * An invitation, to a private board for example.
     */
    INVITATION,

    /**
     * A notification, from a host or a bot, stacked by its thread.
     */
    NOTIFICATION,

    /**
     * Messages function sets need to keep working; always accepted.
     */
    SYSTEM;

}
