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

package net.nosial.socialbox.objects.p2p;

/**
 * What a device of a group call sends and how many receivers it serves.
 *
 * @param send Whether it sends media, false for a listener.
 * @param directSlots How many receivers it serves its own media to.
 * @param forwardSlots How many receivers it forwards each other stream to.
 */
public record P2pCapacity(boolean send, int directSlots, int forwardSlots)
{
    public static final int MAX_SLOTS = 1_000;

    /**
     * Returns whether the slots are within bounds.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.directSlots >= 0 && this.directSlots <= MAX_SLOTS && this.forwardSlots >= 0 && this.forwardSlots <= MAX_SLOTS;
    }
}
