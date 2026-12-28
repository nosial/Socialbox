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

public interface SpaceSubscriptionInterface
{
    /**
     * Returns the space.
     *
     * @return The space.
     */
    SpaceAddressInterface space();

    /**
     * Returns when the account followed the space.
     *
     * @return The time in milliseconds.
     */
    long added();

    /**
     * Returns the log head the account last verified.
     *
     * @return The head, null if none.
     */
    AccountLogHead logHead();

    /**
     * Returns a private space's nonce.
     *
     * @return The nonce, null for a public space.
     */
    byte[] nonce();

    /**
     * Returns a private space's secrets, by epoch.
     *
     * @return The secrets.
     */
    List<SpaceSecrets> secrets();

    /**
     * Returns a private space's owner secret, held by its owner only.
     *
     * @return The secret, null if not the owner.
     */
    byte[] ownerSecret();

    /**
     * Returns this subscription with another log head and other keys.
     *
     * @param head The log head.
     * @param secrets The secrets.
     * @param ownerSecret The owner secret, null if not the owner.
     * @return The subscription.
     */
    SpaceSubscriptionInterface withKeys(AccountLogHead head, List<SpaceSecrets> secrets, byte[] ownerSecret);
}
