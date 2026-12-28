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

package net.nosial.socialbox.server.classes.streams;

import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;

import java.util.ArrayList;
import java.util.List;

final class SpaceStreams
{
    /**
     * Reads a private space's sealed records after a position.
     *
     * @param space The space.
     * @param after The position.
     * @param limit The most records.
     * @return The page, whose items are sealed records.
     */
    static UpdatePage sealed(SpaceAddressInterface space, long after, int limit)
    {
        CursorPage<SealedRecord> page = PrivateSpaceManager.get(space, after, limit);
        return new UpdatePage(space.toString(), after, new ArrayList<>(page.items()), Math.max(after, page.cursor()), page.more(), false, null, null);
    }

    /**
     * Wraps one changes object of a public space (its log entries and items after a position) as a page.
     *
     * @param stream The space.
     * @param after The position.
     * @param changes The changes, null if none.
     * @param empty Whether the changes hold nothing.
     * @param cursor The position after them.
     * @param more Whether more wait.
     * @return The page, holding the changes object as its one item.
     */
    static UpdatePage changes(String stream, long after, Object changes, boolean empty, long cursor, boolean more)
    {
        return new UpdatePage(stream, after, changes == null || empty ? List.of() : List.of(changes), Math.max(after, cursor), more, false, null, null);
    }
}
