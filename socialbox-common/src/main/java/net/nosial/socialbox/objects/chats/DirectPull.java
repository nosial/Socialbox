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

package net.nosial.socialbox.objects.chats;

import java.util.List;

/**
 * A page of an account's direct chat relay.
 *
 * @param envelopes The envelopes, oldest first.
 * @param cursor Where to continue.
 * @param more Whether more is waiting.
 * @param floor The oldest position the relay still holds; a device behind it catches up from another device.
 */
public record DirectPull(List<ChatEnvelope> envelopes, long cursor, boolean more, long floor)
{
}
