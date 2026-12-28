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

package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;

import java.util.List;

/**
 * What a public chat or board lets a bot do, by the space's signed log.
 *
 * @param role The bot's role, administrator where it takes part.
 * @param permissions The permissions it was given.
 * @param missing The permissions the bot asks for that it was not given.
 */
public record SpaceAccess(SpaceRole role, List<SpacePermission> permissions, List<SpacePermission> missing)
{
    /**
     * Copies the lists.
     */
    public SpaceAccess
    {
        permissions = List.copyOf(permissions);
        missing = List.copyOf(missing);
    }
}
