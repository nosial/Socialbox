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

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;

public interface AddressInterface
{
    /**
     * Returns the domain the address lives in.
     *
     * @return The domain.
     */
    String domain();

    /**
     * Parses an address.
     *
     * @param value The address.
     * @return The address.
     * @throws SocialboxException With INVALID_ADDRESS if the value is no valid address.
     */
    static AddressInterface parse(String value)
    {
        if(value == null || value.isEmpty())
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "The address is empty");
        }

        return switch(value.charAt(0))
        {
            case BoardAddress.PREFIX -> BoardAddress.parse(value);
            case ChatAddress.PREFIX -> ChatAddress.parse(value);
            default -> PeerAddress.parse(value);
        };
    }

    /**
     * Parses an address of any type, or returns null if it is none.
     *
     * @param value The address.
     * @return The address, or null if malformed.
     */
    static AddressInterface tryParse(String value)
    {
        try
        {
            return parse(value);
        }
        catch(SocialboxException e)
        {
            return null;
        }
    }
}
