package net.nosial.socialbox.enums.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * The part an alias plays in a message (inbox section 1).
 */
public enum AliasRole implements NamedEnumInterface
{
    /**
     * A role of a newer protocol minor; shown as a participant.
     */
    @JsonEnumDefaultValue
    UNKNOWN("unknown"),

    /**
     * Whom the message is from on the other network; the signed sender relays it.
     */
    FROM("from"),

    /**
     * A recipient on the other network.
     */
    TO("to"),

    /**
     * A copied recipient on the other network.
     */
    CC("cc"),

    /**
     * Someone the message is about or who took part (a notification's commenters, a thread's members).
     */
    PARTICIPANT("participant");

    private final String name;

    AliasRole(String name)
    {
        this.name = name;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getName()
    {
        return this.name;
    }
}
