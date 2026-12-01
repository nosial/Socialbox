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
     * A board or group chat, offered to join (public) or to ask to join (private).
     */
    SPACE("space");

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
