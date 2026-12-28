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

package net.nosial.socialbox.objects.contacts;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * A scoped pass of one account, which a message hands its other recipients so all of them can answer in the thread, hidden
 * accounts included.
 *
 * @param account The account.
 * @param pass The scoped pass.
 */
public record SharedPass(PeerAddress account, ReachPass pass)
{
    /**
     * Returns whether this is a pass for a thread, or one the members of a private space hold.
     *
     * @param threadUuid The thread, may be null.
     * @return True if well formed and of one of those scopes.
     */
    public boolean isFor(UUID threadUuid)
    {
        return this.account != null && !this.account.isHost() && this.pass != null && (this.pass.isFor(threadUuid) || this.pass.isForSpace());
    }
}
