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

import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.CryptographyException;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.AddressInterface;

import java.util.Locale;
import java.util.Set;

public record PeerAddress(String username, String domain) implements AddressInterface
{
    private static final Set<String> RESERVED_USERNAMES = Set.of("host", "admin", "root", "system", "anonymous", "guest", "support", "abuse", "postmaster");

    /**
     * Validates the address on construction.
     *
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if the address is malformed.
     */
    public PeerAddress
    {
        username = username == null ? null : username.toLowerCase(Locale.ROOT);
        domain = domain == null ? null : domain.toLowerCase(Locale.ROOT);
        if(!Validate.username(username))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Invalid username");
        }

        if(!Validate.domain(domain))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Invalid domain");
        }
    }

    /**
     * Parses an address.
     *
     * @param address The address string.
     * @return The parsed address.
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if the address is malformed.
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static PeerAddress parse(String address)
    {
        if(address == null || address.length() > Validate.MAX_PEER_ADDRESS_LENGTH)
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Invalid address");
        }

        int separator = address.indexOf('@');
        if(separator <= 0 || separator != address.lastIndexOf('@'))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Addresses must have the form username@domain");
        }

        return new PeerAddress(address.substring(0, separator), address.substring(separator + 1));
    }

    /**
     * Returns whether the string is a valid address.
     *
     * @param address The address string.
     * @return True if valid.
     */
    public static boolean isValid(String address)
    {
        try
        {
            parse(address);
            return true;
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return false;
        }
    }

    /**
     * Returns the host address of a domain, {@code host@domain}, used by servers acting as clients.
     *
     * @param domain The domain.
     * @return The host address.
     */
    public static PeerAddress host(String domain)
    {
        return new PeerAddress(Protocol.HOST_USERNAME, domain);
    }


    /**
     * Returns whether this is a host address.
     *
     * @return True for {@code host@domain}.
     */
    public boolean isHost()
    {
        return Protocol.HOST_USERNAME.equals(this.username);
    }

    /**
     * Returns whether the username is reserved and cannot be registered: the reserved names and any name starting
     * with an underscore.
     *
     * @return True if reserved.
     */
    public boolean isReserved()
    {
        return RESERVED_USERNAMES.contains(this.username) || this.username.startsWith("_");
    }

    /**
     * Returns whether the address is a bot's: its username ends in {@code bot}. Only bots may use such usernames, so
     * anyone can tell a bot from its address alone.
     *
     * @return True for bot addresses.
     */
    public boolean isBot()
    {
        return isBotUsername(this.username);
    }

    /**
     * Returns whether a username is a bot's: it ends in {@code bot}.
     *
     * @param username The (folded) username.
     * @return True for bot usernames.
     */
    public static boolean isBotUsername(String username)
    {
        return username != null && username.endsWith("bot");
    }

    /**
     * Returns the address string.
     *
     * @return The address string.
     */
    @JsonValue
    @Override
    public String toString()
    {
        return this.username + "@" + this.domain;
    }
}
