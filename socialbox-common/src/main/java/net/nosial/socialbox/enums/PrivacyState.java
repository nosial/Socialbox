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

package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum PrivacyState implements NamedEnumInterface
{
    /**
     * Visible to anyone who may resolve the account through {@code peersResolve}.
     */
    PUBLIC,

    /**
     * Visible to the owner's contacts, the peers holding a contact reach pass with its trust grant.
     */
    CONTACTS,

    /**
     * Visible to the owner's own sessions (and their server, which may need it to operate) only.
     */
    PRIVATE;

    /**
     * Returns whether a field of this privacy is visible to peers other than the owner.
     *
     * @return True if the field is visible to others.
     */
    public boolean isPublic()
    {
        return this == PUBLIC;
    }
}
