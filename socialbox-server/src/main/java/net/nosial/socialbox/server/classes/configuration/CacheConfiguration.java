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

package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code cache} section (in-process cache).
 *
 * @param enabled Whether records are cached.
 * @param ttl How long records stay cached, in milliseconds.
 * @param maxSize The maximum number of records per cache.
 */
public record CacheConfiguration(boolean enabled, long ttl, long maxSize)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static CacheConfiguration load()
    {
        return new CacheConfiguration(Configuration.getBoolean("cache.enabled"), Configuration.getLong("cache.ttl", 1_000, 86_400_000), Configuration.getLong("cache.max_size", 1, Long.MAX_VALUE));
    }
}
