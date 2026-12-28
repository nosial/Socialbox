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

package net.nosial.socialbox.client.classes.stores;

import net.nosial.socialbox.client.interfaces.HostKeyStoreInterface;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class MemoryHostKeyStore implements HostKeyStoreInterface
{
    private final Map<String, List<HostKeyFingerprint>> pins;

    /**
     * Creates an empty store.
     */
    public MemoryHostKeyStore()
    {
        this.pins = new ConcurrentHashMap<>();
    }

    @Override
    public List<HostKeyFingerprint> getPinnedKeys(String domain)
    {
        return this.pins.getOrDefault(domain, List.of());
    }

    @Override
    public void setPinnedKeys(String domain, List<HostKeyFingerprint> keys)
    {
        this.pins.put(domain, List.copyOf(keys));
    }
}
