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

import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * What the origin server says about a public or personal board. Everything here also follows from the board's signed
 * log; clients that care replay the log ({@code boardsGetLog}) and compare. Nobody joins a public or personal board,
 * and the server keeps no list of members or followers, so there is no count of either.
 *
 * @param board The board.
 * @param type The type.
 * @param settings The settings.
 * @param owner The owner.
 * @param admins The number of administrators.
 * @param posts The number of posts.
 * @param logHead The head of the board's log, null while it is empty.
 * @param created When the board was created (ms), 0 for a personal board never used.
 * @param deleted Whether its owner deleted it (its log says so).
 */
public record BoardInfo(BoardAddress board, BoardType type, BoardSettings settings, PeerAddress owner, int admins, long posts, AccountLogHead logHead, long created, boolean deleted)
{
}
