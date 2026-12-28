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

import net.nosial.socialbox.objects.server.HostKeyFingerprint;

import java.util.List;

/**
 * The new host keys the user accepted for a domain whose server started over, one record of the sealed
 * {@code core.host_keys} collection, so the user's other devices do not ask again (core section 4.4).
 *
 * @param keys The keys' fingerprints.
 * @param accepted When the user accepted them (ms). What the account followed at the domain before then is gone.
 */
public record AcceptedHostKeys(List<HostKeyFingerprint> keys, long accepted)
{
    /**
     * Copies the keys.
     */
    public AcceptedHostKeys
    {
        keys = keys == null ? List.of() : List.copyOf(keys);
    }
}
