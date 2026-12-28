/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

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
     * Returns the topic of the space's device alerts.
     *
     * @return The address followed by {@code #alerts}.
     */
    default String alertTopic()
    {
        return this.topic() + "#alerts";
    }

    /**
     * Returns the thread the space's device alerts share, whoever sends them, so one mute covers them all. It is apart
     * from the space's notification thread, so muting mentions never hides a ban or a change of role. A private space's
     * invitations and new keys are sent in it as well.
     *
     * @return The thread.
     */
    default UUID alertThread()
    {
        return NotificationContent.threadUuid(PeerAddress.host(this.domain()), this.alertTopic());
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
