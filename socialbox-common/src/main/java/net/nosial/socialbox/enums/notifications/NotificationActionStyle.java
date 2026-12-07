package net.nosial.socialbox.enums.notifications;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum NotificationActionStyle implements NamedEnumInterface
{
    /**
     * A plain button.
     */
    @JsonEnumDefaultValue
    DEFAULT,

    /**
     * The suggested action.
     */
    PRIMARY,

    /**
     * An action that removes or refuses something.
     */
    DANGER
}
