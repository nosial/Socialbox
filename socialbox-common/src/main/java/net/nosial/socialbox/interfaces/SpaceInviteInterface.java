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

import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.util.List;

public interface SpaceInviteInterface
{
    /**
     * Returns the space.
     *
     * @return The space, null if the message names none.
     */
    SpaceAddressInterface space();

    /**
     * Returns the space's nonce.
     *
     * @return The nonce.
     */
    byte[] nonce();

    /**
     * Returns the secrets sent, by epoch.
     *
     * @return The secrets.
     */
    List<SpaceSecrets> secrets();

    /**
     * Returns the log head the sender saw.
     *
     * @return The head.
     */
    AccountLogHead logHead();

    /**
     * Returns the owner secret, sent only when the space is handed over.
     *
     * @return The secret, null otherwise.
     */
    byte[] ownerSecret();
}
