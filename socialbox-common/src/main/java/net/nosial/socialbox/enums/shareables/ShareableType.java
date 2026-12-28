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

package net.nosial.socialbox.enums.shareables;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * The types of shareable objects. Clients show a type they do not know as unsupported and never act on
 * it.
 */
public enum ShareableType implements NamedEnumInterface
{
    /**
     * A type of a newer protocol minor; shown as unsupported.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * A file, optionally described as media (an image, a video, audio) for clients to render.
     */
    FILE,

    /**
     * An account, offered as a contact.
     */
    CONTACT,

    /**
     * A hotlink (an account, a space, an item or a file), shown as a card from what its origin holds.
     */
    LINK;
}
