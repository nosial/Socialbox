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

package net.nosial.socialbox.enums.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.util.List;

/**
 * What a message mainly shares, carried in its sealed summary so clients file it in the matching subfolder of Shared
 * (files, media, contacts and links) without opening the body.
 */
public enum SharedCategory implements NamedEnumInterface
{
    /**
     * A category of a newer protocol minor; filed in Shared itself.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Plain files.
     */
    FILES,

    /**
     * Images, videos, recordings.
     */
    MEDIA,

    /**
     * Contacts.
     */
    CONTACTS,

    /**
     * Hotlinks (accounts, spaces, items, files).
     */
    LINKS;

    /**
     * Returns the category of what a message shares: that of its first shareable.
     *
     * @param items The shareables.
     * @return The category, null if it shares nothing.
     */
    public static SharedCategory of(List<Shareable> items)
    {
        if(items == null || items.isEmpty() || items.getFirst() == null || items.getFirst().type() == null)
        {
            return null;
        }

        Shareable first = items.getFirst();
        return switch(first.type())
        {
            case FILE -> first.media() != null ? MEDIA : FILES;
            case CONTACT -> CONTACTS;
            case LINK -> LINKS;
            case UNKNOWN -> UNKNOWN;
        };
    }
}
