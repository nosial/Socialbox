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
                .expireAfterWrite(Duration.ofSeconds(configuration.ttl()))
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
                .expireAfterAccess(Duration.ofSeconds(configuration.ttl()))
                .build();
    }
}
