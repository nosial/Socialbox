package net.nosial.socialbox.objects.addresses;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.SpaceType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;

import java.util.regex.Pattern;

public record BoardAddress(String name, String domain) implements SpaceAddressInterface
{
    public static final char PREFIX = '!';
    private static final Pattern PRIVATE_NAME = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * Validates the address on construction.
     *
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if the address is malformed.
     */
    public BoardAddress
    {
        // Addresses are case-insensitive
        name = name == null ? null : name.toLowerCase(java.util.Locale.ROOT);
        domain = domain == null ? null : domain.toLowerCase(java.util.Locale.ROOT);
        if(name == null || !(Validate.username(name) || PRIVATE_NAME.matcher(name).matches()))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Invalid board name");
        }

        if(!Validate.domain(domain))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Invalid domain");
        }
    }

    /**
     * Parses a board address.
     *
     * @param address The address, {@code !name@domain}.
     * @return The address.
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if malformed.
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static BoardAddress parse(String address)
    {
        if(address == null || address.length() < 4 || address.length() > 320 || address.charAt(0) != PREFIX)
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Board addresses have the form !name@domain");
        }

        int separator = address.indexOf('@');
        if(separator <= 1 || separator != address.lastIndexOf('@'))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Board addresses have the form !name@domain");
        }

        return new BoardAddress(address.substring(1, separator), address.substring(separator + 1));
    }

    /**
     * Returns the personal board of an account.
     *
     * @param owner The account.
     * @return The board.
     */
    public static BoardAddress personal(PeerAddress owner)
    {
        return new BoardAddress(owner.username(), owner.domain());
    }

    /**
     * Returns whether this is a private (end-to-end encrypted) board.
     *
     * @return True for private boards.
     */
    @Override
    public boolean isPrivate()
    {
        return PRIVATE_NAME.matcher(this.name).matches();
    }

    /**
     * Returns the account a board of this name would belong to as a personal board.
     *
     * @return The account address, null for private boards.
     */
    public PeerAddress ownerIfPersonal()
    {
        return this.isPrivate() ? null : new PeerAddress(this.name, this.domain);
    }

    /**
     * Returns the notification thread of a post on this board: the post and every comment under it.
     *
     * @param postUuid The post.
     * @return The topic, {@code !name@domain#<post uuid>}.
     */
    public String thread(java.util.UUID postUuid)
    {
        return this + "#" + postUuid;
    }

    /**
     * Returns the files container of the board's media (its address, {@code !name@domain}).
     *
     * @return The container.
     */
    @Override
    public String container()
    {
        return this.toString();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SpaceType spaceType()
    {
        return SpaceType.BOARD;
    }

    /**
     * Returns the address string.
     *
     * @return {@code !name@domain}.
     */
    @JsonValue
    @Override
    public String toString()
    {
        return PREFIX + this.name + "@" + this.domain;
    }
}
