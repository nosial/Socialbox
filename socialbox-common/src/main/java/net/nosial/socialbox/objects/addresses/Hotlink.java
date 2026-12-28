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
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.HotlinkType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.AddressInterface;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A hotlink names one thing of the protocol. It may name an account ({@code alice@coffee.com}), a board
 * ({@code !technology@coffee.com}) or a group chat ({@code #lounge@teapot.com}). It may name one item of a space,
 * which is a board's post or comment or a group chat's message ({@code !technology@coffee.com#<uuid>}). It may also
 * name a file of an account or of a space's container ({@code alice@coffee.com/<uuid>}). A hotlink names a thing and
 * proves nothing. The client resolves it at the target's origin and verifies what it gets like anything else, and it
 * never carries a key.
 *
 * @param target The account or space.
 * @param itemUuid The item of the space, null if the hotlink names no item.
 * @param fileUuid The file, null if the hotlink names no file.
 */
public record Hotlink(AddressInterface target, UUID itemUuid, UUID fileUuid)
{
    public static final int MAX_LENGTH = Validate.MAX_ADDRESS_LENGTH + 37;
    private static final String UUID_FORM = "[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}";
    private static final Pattern IN_TEXT = Pattern.compile("(?<![\\w.%+@!#/:-])[@!#]?[A-Za-z0-9._-]{1,64}@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}" + "(?:[#/]" + UUID_FORM + ")?(?![\\w@-]|[#/][0-9A-Za-z])");
    private static final Pattern URL = Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*://[^\\s<>\"]+");

    /**
     * A hotlink found in a text.
     *
     * @param offset Where it starts (UTF-16 code units, as the text's string indexes it).
     * @param length How long it is, a leading {@code @} included.
     * @param link The hotlink.
     */
    public record Found(int offset, int length, Hotlink link)
    {
    }

    /**
     * Validates the hotlink on construction.
     *
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if the target is missing, if it names both an item and a file, or an item of an account.
     */
    public Hotlink
    {
        if(target == null || (itemUuid != null && fileUuid != null))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Hotlinks name an account or a space, and at most an item or a file of it");
        }

        if(itemUuid != null && !(target instanceof SpaceAddressInterface))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Only spaces have items");
        }
    }

    /**
     * Parses a hotlink, folded to lower case.
     *
     * @param value The hotlink.
     * @return The hotlink.
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if it is no hotlink.
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static Hotlink parse(String value)
    {
        if(value == null || value.length() < 3 || value.length() > MAX_LENGTH)
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Invalid hotlink");
        }

        String folded = value.toLowerCase(Locale.ROOT);
        int at = folded.indexOf('@');
        if(at < 0)
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Hotlinks name an address");
        }

        int item = folded.indexOf('#', at);
        int file = folded.indexOf('/', at);
        int separator = item < 0 ? file : (file < 0 ? item : Math.min(item, file));
        AddressInterface target = AddressInterface.parse(separator < 0 ? folded : folded.substring(0, separator));
        if(separator < 0)
        {
            return new Hotlink(target, null, null);
        }

        UUID uuid = uuid(folded.substring(separator + 1));
        return separator == item ? new Hotlink(target, uuid, null) : new Hotlink(target, null, uuid);
    }

    /**
     * Parses a hotlink, or returns null if the value is none.
     *
     * @param value The value, may be null.
     * @return The hotlink, or null.
     */
    public static Hotlink tryParse(String value)
    {
        try
        {
            return value == null ? null : parse(value.trim());
        }
        catch(SocialboxException e)
        {
            return null;
        }
    }

    /**
     * Finds the hotlinks of a text in order, outside URLs of other schemes. Each is only a candidate (a plain mail
     * address has the shape of an account) until it resolves.
     *
     * @param text The text, may be null.
     * @return Where each hotlink is.
     */
    public static List<Found> scan(String text)
    {
        List<Found> found = new ArrayList<>();
        if(text == null || text.isEmpty())
        {
            return found;
        }

        List<int[]> urls = new ArrayList<>();
        Matcher url = URL.matcher(text);
        while(url.find())
        {
            urls.add(new int[]{url.start(), url.end()});
        }

        Matcher matcher = IN_TEXT.matcher(text);
        while(matcher.find())
        {
            int start = matcher.start();
            int end = matcher.end();
            if(urls.stream().anyMatch(range -> start < range[1] && end > range[0]))
            {
                continue;
            }

            String value = matcher.group();
            Hotlink link = tryParse(value.charAt(0) == '@' ? value.substring(1) : value);
            if(link != null && (value.charAt(0) != '@' || link.type() == HotlinkType.ACCOUNT))
            {
                found.add(new Found(start, end - start, link));
            }
        }

        return found;
    }

    /**
     * Finds the hotlinks of a text, in order, each once.
     *
     * @param text The text, may be null.
     * @return The hotlinks.
     */
    public static List<Hotlink> find(String text)
    {
        List<Hotlink> links = new ArrayList<>();
        for(Found found : scan(text))
        {
            if(!links.contains(found.link()))
            {
                links.add(found.link());
            }
        }

        return links;
    }

    /**
     * Returns a hotlink to an account or a space.
     *
     * @param target The account or space.
     * @return The hotlink.
     */
    public static Hotlink of(AddressInterface target)
    {
        return new Hotlink(target, null, null);
    }

    /**
     * Returns a hotlink to a board's post or comment, or a group chat's message.
     *
     * @param space The space.
     * @param itemUuid The item.
     * @return The hotlink.
     */
    public static Hotlink item(SpaceAddressInterface space, UUID itemUuid)
    {
        if(itemUuid == null)
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "Item hotlinks name an item");
        }

        return new Hotlink(space, itemUuid, null);
    }

    /**
     * Returns a hotlink to a file of an account or of a space's container.
     *
     * @param location The account or space.
     * @param fileUuid The file.
     * @return The hotlink.
     */
    public static Hotlink file(AddressInterface location, UUID fileUuid)
    {
        if(fileUuid == null)
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "File hotlinks name a file");
        }

        return new Hotlink(location, null, fileUuid);
    }

    /**
     * Returns what the hotlink names.
     *
     * @return The type.
     */
    public HotlinkType type()
    {
        if(this.fileUuid != null)
        {
            return HotlinkType.FILE;
        }

        if(this.itemUuid != null)
        {
            return HotlinkType.ITEM;
        }

        return switch(this.target)
        {
            case PeerAddress ignored -> HotlinkType.ACCOUNT;
            case BoardAddress ignored -> HotlinkType.BOARD;
            case ChatAddress ignored -> HotlinkType.CHAT;
            default -> HotlinkType.UNKNOWN;
        };
    }

    /**
     * Returns the space the hotlink names or lies in.
     *
     * @return The space, null for an account and its files.
     */
    public SpaceAddressInterface space()
    {
        return this.target instanceof SpaceAddressInterface space ? space : null;
    }

    /**
     * Returns the hotlink's text.
     *
     * @return The target, followed by {@code #<item uuid>} or {@code /<file uuid>} when it names one.
     */
    @JsonValue
    @Override
    public String toString()
    {
        if(this.itemUuid != null)
        {
            return this.target + "#" + this.itemUuid;
        }

        return this.fileUuid != null ? this.target + "/" + this.fileUuid : this.target.toString();
    }

    /**
     * Parses a canonical UUID value for a hotlink item or file.
     *
     * @param value The UUID text.
     * @return The parsed UUID.
     * @throws SocialboxException With {@link StandardError#INVALID_ADDRESS} if the value is not a canonical UUID.
     */
    private static UUID uuid(String value)
    {
        try
        {
            UUID uuid = UUID.fromString(value);
            if(uuid.toString().equals(value))
            {
                return uuid;
            }
        }
        catch(IllegalArgumentException e)
        {
            // Refused below
        }

        throw new SocialboxException(StandardError.INVALID_ADDRESS, "A hotlink's item or file is a UUID");
    }
}
