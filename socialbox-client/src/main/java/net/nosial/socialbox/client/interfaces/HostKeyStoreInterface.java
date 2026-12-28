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

package net.nosial.socialbox.client.interfaces;

import net.nosial.socialbox.objects.server.HostKeyFingerprint;

import java.util.List;

public interface HostKeyStoreInterface
{
    /**
     * Returns the keys pinned for a domain.
     *
     * @param domain The domain.
     * @return The pinned keys, empty if the domain was never seen.
     */
    List<HostKeyFingerprint> getPinnedKeys(String domain);

    /**
     * Replaces the keys pinned for a domain.
     *
     * @param domain The domain.
     * @param keys The pinned keys.
     */
    void setPinnedKeys(String domain, List<HostKeyFingerprint> keys);
}
