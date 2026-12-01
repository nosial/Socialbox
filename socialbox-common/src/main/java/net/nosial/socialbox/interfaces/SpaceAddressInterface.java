package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;

public interface SpaceAddressInterface extends AddressInterface
{
    /**
     * Returns the space's name.
     *
     * @return The name.
     */
    String name();

    /**
     * Returns whether this is a private (end-to-end encrypted) space.
     *
     * @return True for private spaces.
     */
    boolean isPrivate();

    /**
     * Returns the files container of the space ({@code board:name!@domain}, {@code chat:#name@domain}).
     *
     * @return The container.
     */
    String container();

    /**
     * Returns the kind of space, which names its function set and domain labels.
     *
     * @return The type.
     */
    SpaceType spaceType();
}
