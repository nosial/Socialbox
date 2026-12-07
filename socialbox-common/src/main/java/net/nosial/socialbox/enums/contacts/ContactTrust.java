package net.nosial.socialbox.enums.contacts;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum ContactTrust implements NamedEnumInterface
{
    /**
     * Seen and pinned automatically on first contact (trust on first use).
     */
    @JsonEnumDefaultValue
    KNOWN,

    /**
     * The user verified the account key out of band.
     */
    TRUSTED,

    /**
     * The user blocked the contact; clients hide what it sends.
     */
    BLOCKED
}
