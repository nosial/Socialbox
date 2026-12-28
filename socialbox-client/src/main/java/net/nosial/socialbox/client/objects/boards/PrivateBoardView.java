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

package net.nosial.socialbox.client.objects.boards;

import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardState;

import java.util.List;

/**
 * A private board as its member's client reconstructs it from the decrypted records. It holds the log replayed with the
 * board's rules, and the posts and comments that the rules allow, with their votes counted. Records that break the
 * rules, or whose signatures do not belong to their authors, are left out.
 *
 * @param state The board's state.
 * @param items The posts and comments, oldest first.
 */
public record PrivateBoardView(BoardState state, List<BoardItemView> items)
{
    /**
     * Returns the posts and comments that carry files, newest first, as {@code boardsListFiles} does for a public board.
     *
     * @return The posts and comments.
     */
    public List<BoardItemView> files()
    {
        return this.items.reversed().stream().filter(view -> view.content() != null && !view.content().media().isEmpty()).toList();
    }
}
