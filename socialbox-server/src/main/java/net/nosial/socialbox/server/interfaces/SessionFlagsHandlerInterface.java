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

package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.server.objects.AccountRow;

import java.util.Set;

public interface SessionFlagsHandlerInterface
{
    /**
     * Adds or removes the flags of a local account's session as it is established, which is how plugins add
     * registration and sign-in steps. A session that ends up with no pending challenge is authenticated.
     *
     * @param finish The client's finish.
     * @param account The account.
     * @param registering True if the session registers the account, false if it signs in to it.
     * @param flags The session's flags so far, changed in place.
     */
    void apply(ClientFinish finish, AccountRow account, boolean registering, Set<SessionFlag> flags);
}
