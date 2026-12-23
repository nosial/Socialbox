package net.nosial.socialbox.enums.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum InboxCategory implements NamedEnumInterface
{
    /**
     * A category this implementation does not know. Servers refuse deliveries of unknown categories.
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
    SYSTEM,

    /**
     * A device alert about something happening now (a mention in a chat). It is never put in the mailbox, only held
     * for the account's devices until one of them dismisses it.
     */
    ALERT

}
