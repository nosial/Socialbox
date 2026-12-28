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

package net.nosial.socialbox.objects.spaces;

import java.util.List;

/**
 * What the origin of a private space holds for a member that wants to go on from an epoch.
 *
 * @param epoch The epoch the slots are for. Without a slot it is the first epoch after the one asked from, or that one when it is
 *              the newest.
 * @param base The epoch whose member secret the tags of that epoch's slots derive from, 0 for the first epoch.
 * @param current The newest epoch.
 * @param slots The slots that have one of the tags asked for.
 */
public record SpaceKeys(long epoch, long base, long current, List<SpaceKeySlot> slots)
{
    /**
     * Normalizes the slots.
     */
    public SpaceKeys
    {
        slots = slots == null ? List.of() : List.copyOf(slots);
    }
}
