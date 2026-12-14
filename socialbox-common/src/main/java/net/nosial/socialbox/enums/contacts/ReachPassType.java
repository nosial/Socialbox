package net.nosial.socialbox.enums.contacts;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum ReachPassType implements NamedEnumInterface
{
    /**
     * Held by one contact, inside a trust grant: resolve the account, see its CONTACTS fields with the grant, and
     * write to it.
     */
    CONTACT,

    /**
     * A contact link the account shares: resolve the account and write to it.
     */
    LINK,

    /**
     * Carried by what the account publishes: resolve the account to verify its authorship, and nothing else.
     */
    @JsonEnumDefaultValue
    PUBLIC;

    /**
     * Returns whether a pass of this type lets its holder write to the account.
     *
     * @return True for contact and link passes.
     */
    public boolean writes()
    {
        return this != PUBLIC;
    }
}
