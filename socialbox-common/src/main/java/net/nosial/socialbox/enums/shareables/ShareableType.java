package net.nosial.socialbox.enums.shareables;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * The types of shareable objects (section 2.6). Clients show a type they do not know as unsupported and never act on
 * it.
 */
public enum ShareableType implements NamedEnumInterface
{
    /**
     * A type of a newer protocol minor; shown as unsupported.
     */
    @JsonEnumDefaultValue
    UNKNOWN("unknown"),

    /**
     * A file, optionally described as media (an image, a video, audio) for clients to render.
     */
    FILE("file"),

    /**
     * An account, offered as a contact.
     */
    CONTACT("contact"),

    /**
     * A hotlink (an account, a space, an item or a file), shown as a card from what its origin holds.
     */
    LINK("link");

    private final String name;

    ShareableType(String name)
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
