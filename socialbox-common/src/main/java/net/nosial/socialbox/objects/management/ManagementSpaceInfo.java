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

package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * A board or group chat a server hosts, as its administrators see it. A private space shows only what the server
 * holds of it, which is its address, size and times.
 *
 * @param address The space's address.
 * @param privateSpace Whether it is a private (end-to-end encrypted) space.
 * @param owner Its owner as its log says, null for private spaces.
 * @param listed Whether it is in the directory.
 * @param count The posts of a board or the members of a chat, 0 for private spaces.
 * @param bytes The bytes it counts against its limits.
 * @param withheld Whether the server withheld it.
 * @param created When it was created, in milliseconds.
 */
public record ManagementSpaceInfo(String address, boolean privateSpace, PeerAddress owner, boolean listed, long count, long bytes, boolean withheld, long created)
{
}
