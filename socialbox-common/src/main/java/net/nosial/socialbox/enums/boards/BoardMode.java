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

package net.nosial.socialbox.enums.boards;

import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum BoardMode implements NamedEnumInterface
{
    /**
     * Everyone who is not banned starts posts, comments and votes (posting {@code everyone}; on a private board also
     * {@code members}).
     */
    DISCUSSION,

    /**
     * Only the owner and its administrators start posts (posting {@code owners} or {@code admins}); comments and votes
     * stay on unless the board turns them off.
     */
    BROADCAST;

    /**
     * Returns the mode a posting setting puts a board in.
     *
     * @param posting Who may start posts.
     * @return The mode.
     */
    public static BoardMode of(SpacePosting posting)
    {
        return posting == SpacePosting.EVERYONE || posting == SpacePosting.MEMBERS ? DISCUSSION : BROADCAST;
    }
}
