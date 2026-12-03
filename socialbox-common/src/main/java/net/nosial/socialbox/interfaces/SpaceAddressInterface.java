package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The address of a space, a board ({@code !name@domain}) or a group chat ({@code #name@domain}). Both types share one
 * shape: a prefix, a name (a username-like name, or 64 hexadecimal digits for a private space), {@code @}, a domain,
 * compared and stored in lower case.
 */
public interface SpaceAddressInterface extends AddressInterface
{
    /**
     * The names of private spaces, 64 hexadecimal digits, derived from their first keys.
     */
    Pattern PRIVATE_NAME = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * Returns the space's name.
     *
     * @return The name.
     */
    String name();

    /**
     * Returns the type of space, which names its function set and domain labels.
     *
     * @return The type.
     */
    SpaceType spaceType();

    /**
     * Returns whether this is a private (end-to-end encrypted) space.
     *
     * @return True for private spaces.
     */
    default boolean isPrivate()
    {
        return PRIVATE_NAME.matcher(this.name()).matches();
    }

    /**
     * Returns the files container of the space: its address ({@code !name@domain}, {@code #name@domain}).
     *
     * @return The container.
     */
    default String container()
    {
        return this.toString();
    }

    /**
     * Returns the notification topic of the space: its address.
     *
     * @return The topic.
     */
    default String topic()
    {
        return this.container();
    }

    /**
     * Lower-cases a space name or domain, as every space address is compared and stored.
     *
     * @param value The value, may be null.
     * @return The value in lower case, or null.
     */
    static String lower(String value)
    {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }

    /**
     * Refuses a malformed space name or domain (already lower-cased).
     *
     * @param type The type of space, for the message ("board", "chat").
     * @param name The name.
     * @param domain The domain.
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS}.
     */
    static void requireValid(String type, String name, String domain)
    {
        if(name == null || !(Validate.username(name) || PRIVATE_NAME.matcher(name).matches()))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Invalid " + type + " name");
        }

        if(!Validate.domain(domain))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Invalid domain");
        }
    }

    /**
     * Splits a space address into its name and domain.
     *
     * @param address The address.
     * @param prefix The type's prefix.
     * @param form The address form, for the message ("!name@domain").
     * @return The name and the domain.
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if malformed.
     */
    static String[] split(String address, char prefix, String form)
    {
        int separator = address == null ? -1 : address.indexOf('@');
        if(address == null || address.length() < 4 || address.length() > Validate.MAX_ADDRESS_LENGTH || address.charAt(0) != prefix ||
                separator <= 1 || separator != address.lastIndexOf('@'))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Addresses of this type have the form " + form);
        }

        return new String[]{address.substring(1, separator), address.substring(separator + 1)};
    }
}
