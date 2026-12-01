package net.nosial.socialbox.enums.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.util.List;

/**
 * What a message mainly shares, carried in its sealed summary so clients file it in the matching subfolder of Shared
 * (files, media, contacts, boards and chats) without opening the body (inbox section 5).
 */
public enum SharedCategory implements NamedEnumInterface
{
    /**
     * A category of a newer protocol minor; filed in Shared itself.
     */
    @JsonEnumDefaultValue
    UNKNOWN("unknown"),

    /**
     * Plain files.
     */
    FILES("files"),

    /**
     * Images, videos, recordings.
     */
    MEDIA("media"),

    /**
     * Contacts.
     */
    CONTACTS("contacts"),

    /**
     * Boards and chats.
     */
    SPACES("spaces");

    private final String name;

    SharedCategory(String name)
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

    /**
     * Returns the category of what a message shares: that of its first shareable.
     *
     * @param items The shareables.
     * @return The category, null if it shares nothing.
     */
    public static SharedCategory of(List<Shareable> items)
    {
        if(items == null || items.isEmpty() || items.getFirst() == null || items.getFirst().type() == null)
        {
            return null;
        }

        Shareable first = items.getFirst();
        return switch(first.type())
        {
            case FILE -> first.media() != null ? MEDIA : FILES;
            case CONTACT -> CONTACTS;
            case SPACE -> SPACES;
            case UNKNOWN -> UNKNOWN;
        };
    }
}
