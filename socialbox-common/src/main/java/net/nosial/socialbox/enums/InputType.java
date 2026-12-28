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

public enum InputType implements NamedEnumInterface
{
    /**
     * No input; the user confirms (accepting a document) or acts elsewhere (opening a URL).
     */
    NONE,

    /**
     * Free text.
     */
    TEXT,

    /**
     * A password. The client never sends the password itself; it derives a signing key from it and sends the
     * public key to set it, or a signature over the session to answer for it.
     */
    PASSWORD,

    /**
     * A numeric one-time password from an authenticator app.
     */
    OTP
}
