package net.nosial.socialbox.enums.notifications;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum NotificationActionType implements NamedEnumInterface
{
    /**
     * An action this implementation does not know; clients do not show it.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Opens what the notification links to.
     */
    OPEN,

    /**
     * Runs a client command a function set defines (such as {@code boards.join}) with the recipient's own keys, after
     * the recipient confirms. Clients ignore commands they do not know.
     */
    CLIENT,

    /**
     * Tells the bot that sent the notification which action the recipient chose, with an {@code inbox.response}
     * message. Hosts never send such actions.
     */
    RESPOND
}
