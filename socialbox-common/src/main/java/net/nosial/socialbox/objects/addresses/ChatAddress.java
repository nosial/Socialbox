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
