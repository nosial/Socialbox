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

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import java.util.function.UnaryOperator;

public final class SpaceReads
{
    private static final long REFRESH_AGE_MILLIS = 60_000L;
    private static final Cache<String, Read> READS = Caffeine.newBuilder().maximumSize(20_000).expireAfterWrite(Duration.ofSeconds(10)).build();
    private static final ConcurrentHashMap<String, CompletableFuture<Object>> RUNNING = new ConcurrentHashMap<>();
    private static final Cache<String, AtomicLong> VERSIONS = Caffeine.newBuilder().maximumSize(1_000_000).expireAfterAccess(Duration.ofHours(1)).build();
    private static final Cache<String, Long> FORGOTTEN = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(Duration.ofMillis(REFRESH_AGE_MILLIS * 2)).build();
    private static final AtomicLong STAMPS = new AtomicLong();

    /**
     * A stored read. It was built on a full load made at stamp {@code origin} and time {@code loadedMillis}, and refreshes
     * keep both, so the chain of refreshes is bounded in age and never outlives a {@link #forget}.
     */
    private record Read(long version, Object value, long origin, long loadedMillis)
    {
    }

    /**
     * Returns a read of a space, reusing one made since the space last changed.
     *
     * @param space The space (its topic).
     * @param key What is read (for example the position and page size).
     * @param loader Reads it.
     * @param <T> The result type.
     * @return The read.
     */
    public static <T> T read(String space, String key, Supplier<T> loader)
    {
        return update(space, key, loader, null);
    }

    /**
     * Returns a read of a space like {@link #read}, but brings a read made before the space changed up to date with
     * the refresher instead of loading it again. Only reads that grow at their end suit this (a chat's tail); whatever
     * removes from one calls {@link #forget} so the next read loads in full.
     *
     * @param space The space (its topic).
     * @param key What is read.
     * @param loader Reads it in full.
     * @param refresher Brings an older read up to date, may be null to always load.
     * @param <T> The result type.
     * @return The read.
     */
    @SuppressWarnings("unchecked")
    public static <T> T update(String space, String key, Supplier<T> loader, UnaryOperator<T> refresher)
    {
        long version = version(space).get();
        String cacheKey = space + "|" + key;
        Read cached = READS.getIfPresent(cacheKey);
        if(cached != null && cached.version() == version)
        {
            return (T) cached.value();
        }

        String running = cacheKey + "@" + version;
        CompletableFuture<Object> mine = new CompletableFuture<>();
        CompletableFuture<Object> other = RUNNING.putIfAbsent(running, mine);
        if(other != null)
        {
            try
            {
                return (T) other.join();
            }
            catch(CompletionException e)
            {
                throw e.getCause() instanceof RuntimeException cause ? cause : e;
            }
        }

        try
        {
            Long forgotten = FORGOTTEN.getIfPresent(cacheKey);
            boolean refresh = refresher != null && cached != null && (forgotten == null || cached.origin() > forgotten) &&
                    System.currentTimeMillis() - cached.loadedMillis() < REFRESH_AGE_MILLIS;
            Read read;
            if(refresh)
            {
                read = new Read(version, refresher.apply((T) cached.value()), cached.origin(), cached.loadedMillis());
            }
            else
            {
                long origin = STAMPS.incrementAndGet();
                read = new Read(version, loader.get(), origin, System.currentTimeMillis());
            }

            READS.put(cacheKey, read);
            mine.complete(read.value());
            return (T) read.value();
        }
        catch(RuntimeException | Error e)
        {
            mine.completeExceptionally(e);
            throw e;
        }
        finally
        {
            RUNNING.remove(running, mine);
        }
    }

    /**
     * Drops a stored read after something was removed from what it holds, so the next read loads in full. A refresh
     * already running keeps its result, but nothing is refreshed from it.
     *
     * @param space The space (its topic).
     * @param key What is read.
     */
    public static void forget(String space, String key)
    {
        String cacheKey = space + "|" + key;
        FORGOTTEN.put(cacheKey, STAMPS.incrementAndGet());
        READS.invalidate(cacheKey);
        changed(space);
    }

    /**
     * Records that a space changed, so reads made before are not reused.
     *
     * @param space The space (its topic).
     */
    public static void changed(String space)
    {
        version(space).set(STAMPS.incrementAndGet());
    }

    /**
     * Returns the changes up to a position. A space's log and its items are read by separate statements, and what is committed
     * between them is seen by the later one only. Whatever lies past the position read before both is left to the next read, so
     * no reader moves past a change it was not given.
     *
     * @param changes The changes, in the order of their positions.
     * @param position Returns a change's position.
     * @param through The position.
     * @param <T> The type of the changes.
     * @return The changes at or before the position.
     */
    public static <T> List<T> upTo(List<T> changes, ToLongFunction<T> position, long through)
    {
        return changes.stream().takeWhile(change -> position.applyAsLong(change) <= through).toList();
    }

    /**
     * Returns the version of a space, which is incremented on each change. Reads made before are not reused.
     *
     * @param space The space (its topic).
     * @return The version.
     */
    private static AtomicLong version(String space)
    {
        return VERSIONS.get(space, ignored -> new AtomicLong(STAMPS.incrementAndGet()));
    }
}
