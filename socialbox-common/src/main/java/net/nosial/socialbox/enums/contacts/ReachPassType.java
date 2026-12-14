package net.nosial.socialbox.enums.contacts;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum ReachPassType implements NamedEnumInterface
{
    /**
     * One contact, inside a trust grant, which with the grant also shows the account's CONTACTS fields.
     */
    CONTACT,

    /**
     * Anyone the account shared a contact link with.
     */
    @JsonEnumDefaultValue
    LINK
}
