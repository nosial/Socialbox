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

package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.objects.addresses.BoardAddress;

import java.util.List;

/**
 * What changed on one board after a cursor, as new log entries and the posts and comments that are new or changed
 * (counts included), oldest change first.
 *
 * @param board The board.
 * @param entries The new log entries.
 * @param items The new or changed items.
 * @param cursor The cursor to continue from.
 * @param more Whether more changes follow.
 */
public record BoardChanges(BoardAddress board, List<BoardEntry> entries, List<BoardItemView> items, long cursor, boolean more)
{
    /**
     * Normalizes the lists.
     */
    public BoardChanges
    {
        entries = entries == null ? List.of() : List.copyOf(entries);
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * Returns whether nothing changed.
     *
     * @return True if there are no entries or items.
     */
    public boolean isEmpty()
    {
        return this.entries.isEmpty() && this.items.isEmpty();
    }
}
