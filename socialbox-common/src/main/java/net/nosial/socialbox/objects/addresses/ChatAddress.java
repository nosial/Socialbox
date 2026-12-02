package net.nosial.socialbox.objects.addresses;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;

import java.util.UUID;

public record ChatAddress(String name, String domain) implements SpaceAddressInterface
{
    public static final char PREFIX = '#';

    /**
     * Validates the address on construction.
     *
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if the address is malformed.
     */
    public ChatAddress
    {
        // Addresses are case-insensitive: compared and stored in lower case
        name = SpaceAddressInterface.lower(name);
        domain = SpaceAddressInterface.lower(domain);
        SpaceAddressInterface.requireValid("chat", name, domain);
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
        String[] parts = SpaceAddressInterface.split(address, PREFIX, "#name@domain");
        return new ChatAddress(parts[0], parts[1]);
    }

    /**
     * Returns the files container of a direct chat on a participant's server (the chat's UUID).
     *
     * @param chatUuid The direct chat.
     * @return The container.
     */
    public static String directContainer(UUID chatUuid)
    {
        return chatUuid.toString();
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
