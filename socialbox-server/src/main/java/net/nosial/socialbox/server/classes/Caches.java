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

package net.nosial.socialbox.server.classes;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.server.classes.configuration.CacheConfiguration;

import java.time.Duration;

public final class Caches
{
    /**
     * Creates a record cache following the cache configuration; a disabled cache holds nothing.
     *
     * @param <K> The key type.
     * @param <V> The value type.
     * @return The cache.
     */
    public static <K, V> Cache<K, V> create()
    {
        CacheConfiguration configuration = Configuration.getCacheConfiguration();
        return Caffeine.newBuilder()
                .maximumSize(configuration.enabled() ? configuration.maxSize() : 0)
                .expireAfterWrite(Duration.ofMillis(configuration.ttl()))
                .build();
    }

    /**
     * Creates a cache like {@link #create()} whose entries expire only when unused for the time to live. Use it only
     * for values every change of which goes through the cache (written or invalidated by the writer), so an entry in
     * use never goes stale and is never reloaded only because it is old.
     *
     * @param <K> The key type.
     * @param <V> The value type.
     * @return The cache.
     */
    public static <K, V> Cache<K, V> createIdle()
    {
        CacheConfiguration configuration = Configuration.getCacheConfiguration();
        return Caffeine.newBuilder()
                .maximumSize(configuration.enabled() ? configuration.maxSize() : 0)
                .expireAfterAccess(Duration.ofMillis(configuration.ttl()))
                .build();
    }
}
