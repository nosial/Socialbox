package net.nosial.socialbox.objects.addresses;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.AddressInterface;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A link to one item of a space (section 2.8), which is a board's post or comment, {@code !name@domain#<item uuid>}, or
 * a group chat's message, {@code #name@domain#<message uuid>}. The space's address comes first; the item follows the
 * last {@code #}, which always comes after the domain (a chat address starts with {@code #} too). A link names an item
 * and proves nothing. The client resolves it at the space's origin and verifies what it gets like anything else.
 *
 * @param space The space.
 * @param itemUuid The item (a post, comment or message).
 */
public record ItemLink(SpaceAddressInterface space, UUID itemUuid)
{
    /**
     * The longest link, made of a space address and a UUID.
     */
    public static final int MAX_LENGTH = Validate.MAX_ADDRESS_LENGTH + 37;

    /**
     * Links within text, made of a space address, {@code #} and a canonical UUID, not part of a longer word.
     */
    private static final Pattern IN_TEXT = Pattern.compile("(?<![A-Za-z0-9._%+@!#-])[!#][A-Za-z0-9._-]{1,64}@[A-Za-z0-9.-]{1,253}#" +
            "[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}(?![0-9A-Za-z-])");

    /**
     * Validates the link on construction.
     *
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if the space or the item is missing.
     */
    public ItemLink
    {
        if(space == null || itemUuid == null)
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Links name a space and an item");
        }
    }

    /**
     * Parses a link.
     *
     * @param value The link, {@code !name@domain#<uuid>} or {@code #name@domain#<uuid>}.
     * @return The link.
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if it is no link to a space's item.
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ItemLink parse(String value)
    {
        if(value == null || value.length() < 4 || value.length() > MAX_LENGTH || (value.charAt(0) != BoardAddress.PREFIX &&
                value.charAt(0) != ChatAddress.PREFIX))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Links have the form !name@domain#<uuid> or #name@domain#<uuid>");
        }

        int at = value.indexOf('@');
        int separator = value.lastIndexOf('#');
        if(at < 0 || separator <= at)
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Links have the form !name@domain#<uuid> or #name@domain#<uuid>");
        }

        String item = value.substring(separator + 1).toLowerCase(Locale.ROOT);
        UUID itemUuid;
        try
        {
            itemUuid = UUID.fromString(item);
        }
        catch(IllegalArgumentException e)
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "A link's item is a UUID");
        }

        // UUID.fromString takes shortened forms; only the canonical one names the item
        if(!itemUuid.toString().equals(item))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "A link's item is a UUID");
        }

        if(!(AddressInterface.parse(value.substring(0, separator)) instanceof SpaceAddressInterface space))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Links name a board or a group chat");
        }

        return new ItemLink(space, itemUuid);
    }

    /**
     * Parses a link, or returns null if the value is none.
     *
     * @param value The value, may be null.
     * @return The link, or null.
     */
    public static ItemLink tryParse(String value)
    {
        try
        {
            return value == null ? null : parse(value.trim());
        }
        catch(SocialboxException e)
        {
            return null;
        }
    }

    /**
     * Finds the links in a text, in order, each once.
     *
     * @param text The text, may be null.
     * @return The links.
     */
    public static List<ItemLink> find(String text)
    {
        List<ItemLink> links = new ArrayList<>();
        if(text == null)
        {
            return links;
        }

        Matcher matcher = IN_TEXT.matcher(text);
        while(matcher.find())
        {
            ItemLink link = tryParse(matcher.group());
            if(link != null && !links.contains(link))
            {
                links.add(link);
            }
        }

        return links;
    }

    /**
     * Returns a link to a board's post or comment.
     *
     * @param board The board.
     * @param itemUuid The item.
     * @return The link.
     */
    public static ItemLink of(BoardAddress board, UUID itemUuid)
    {
        return new ItemLink(board, itemUuid);
    }

    /**
     * Returns a link to a group chat's message.
     *
     * @param chat The chat.
     * @param messageUuid The message.
     * @return The link.
     */
    public static ItemLink of(ChatAddress chat, UUID messageUuid)
    {
        return new ItemLink(chat, messageUuid);
    }

    /**
     * Returns the link's text.
     *
     * @return {@code !name@domain#<uuid>} or {@code #name@domain#<uuid>}.
     */
    @JsonValue
    @Override
    public String toString()
    {
        return this.space + "#" + this.itemUuid;
    }
}
