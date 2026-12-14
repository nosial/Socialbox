package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code cache} section (in-process cache).
 *
 * @param enabled Whether records are cached.
 * @param ttl How long records stay cached, in seconds.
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
        return new CacheConfiguration(Configuration.getBoolean("cache.enabled"), Math.max(1, Configuration.getLong("cache.ttl")), Math.max(1, Configuration.getLong("cache.max_size")));
    }
}
