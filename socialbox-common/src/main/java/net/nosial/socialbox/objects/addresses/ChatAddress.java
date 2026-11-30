package net.nosial.socialbox.objects.addresses;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.SpaceType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;

import java.util.regex.Pattern;

public record ChatAddress(String name, String domain) implements SpaceAddressInterface
{
    public static final char PREFIX = '#';
    private static final Pattern PRIVATE_NAME = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * Validates the address on construction.
     *
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if the address is malformed.
     */
    public ChatAddress
    {
        // Addresses are case-insensitive: compared and stored in lower case
        name = name == null ? null : name.toLowerCase(java.util.Locale.ROOT);
        domain = domain == null ? null : domain.toLowerCase(java.util.Locale.ROOT);
        if(name == null || !(Validate.username(name) || PRIVATE_NAME.matcher(name).matches()))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Invalid chat name");
        }

        if(!Validate.domain(domain))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Invalid domain");
        }
    }

    /**
     * Parses a group chat address.
     *
     * @param address The address, {@code #name@domain}.
     * @return The address.
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if malformed.
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ChatAddress parse(String address)
    {
        if(address == null || address.length() < 4 || address.length() > 320 || address.charAt(0) != PREFIX)
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Chat addresses have the form #name@domain");
        }

        int separator = address.indexOf('@');
        if(separator <= 1 || separator != address.lastIndexOf('@'))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Chat addresses have the form #name@domain");
        }

        return new ChatAddress(address.substring(1, separator), address.substring(separator + 1));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isPrivate()
    {
        return PRIVATE_NAME.matcher(this.name).matches();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String container()
    {
        return this.toString();
    }

    /**
     * Returns the files container of a direct chat on a participant's server (the chat's UUID).
     *
     * @param chatUuid The direct chat.
     * @return The container.
     */
    public static String directContainer(java.util.UUID chatUuid)
    {
        return chatUuid.toString();
    }

    /**
     * Returns the notification topic of this chat ({@code chat:#name@domain}).
     *
     * @return The topic.
     */
    public String topic()
    {
        return this.container();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SpaceType spaceType()
    {
        return SpaceType.CHAT;
    }

    /**
     * Returns the address string.
     *
     * @return {@code #name@domain}.
     */
    @JsonValue
    @Override
    public String toString()
    {
        return PREFIX + this.name + "@" + this.domain;
    }
}
