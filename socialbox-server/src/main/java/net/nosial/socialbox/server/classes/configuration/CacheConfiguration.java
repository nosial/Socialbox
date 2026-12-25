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
