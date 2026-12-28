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

package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * The account a new install was linked to. The user confirms the address before the install signs in with it.
 *
 * @param session The new session's keys and the account's address.
 * @param origin The address the account was created with.
 * @param head The head of the account's log that lists the session.
 * @param passwordKey What the account's password is used together with, needed only until the install is signed in.
 */
public record LinkedAccount(SessionIdentity session, PeerAddress origin, AccountLogHead head, byte[] passwordKey)
{
    /**
     * Returns the account's address, to show before signing in.
     *
     * @return The address.
     */
    public PeerAddress address()
    {
        return this.session.address();
    }
}
