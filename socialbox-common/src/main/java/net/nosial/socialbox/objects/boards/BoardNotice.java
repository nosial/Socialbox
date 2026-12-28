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
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * The data of {@code boards.reply} and {@code boards.changed} events, which a server sends its own accounts about its
 * own boards only; nothing crosses to other servers.
 *
 * @param board The board.
 * @param actor Who replied or acted.
 * @param itemUuid The reply (or the item acted on), null for log changes.
 * @param parentUuid The item that was answered, null if none.
 */
public record BoardNotice(BoardAddress board, PeerAddress actor, UUID itemUuid, UUID parentUuid)
{
}
