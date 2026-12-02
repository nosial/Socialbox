package net.nosial.socialbox.objects.addresses;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;

import java.util.UUID;

/**
 * Address of a board space.
 * <p>
 * A board address is represented as {@code !name@domain}. The name may be a
 * username-like board name or the private-space name form accepted by
 * {@link SpaceAddressInterface}. The domain identifies the server that owns the
 * board.
 * <p>
 * Addresses are case-insensitive and are normalized to lower case during
 * construction and parsing. Malformed names or domains are rejected with
 * {@link SocialboxException} using {@link StandardError#INVALID_ADDRESS}.
 *
 * @param name The board name.
 * @param domain The board domain.
 */
public record BoardAddress(String name, String domain) implements SpaceAddressInterface
{
    public static final char PREFIX = '!';

    /**
     * Validates the address on construction.
     *
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if the address is malformed.
     */
    public BoardAddress
    {
        // Addresses are case-insensitive compared and stored in lower case
        name = SpaceAddressInterface.lower(name);
        domain = SpaceAddressInterface.lower(domain);
        SpaceAddressInterface.requireValid("board", name, domain);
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
        String[] parts = SpaceAddressInterface.split(address, PREFIX, "!name@domain");
        return new BoardAddress(parts[0], parts[1]);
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
    public String thread(UUID postUuid)
    {
        return this + "#" + postUuid;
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
