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

import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

public final class Locks
{
    private static final int STRIPES = 8192;
    private static final ReentrantLock[] LOCKS = new ReentrantLock[STRIPES];

    static
    {
        for(int i = 0; i < STRIPES; i++)
        {
            LOCKS[i] = new ReentrantLock();
        }
    }

    /**
     * Runs work while holding the lock of an entity.
     *
     * @param key The entity's key (a UUID, an address, a domain).
     * @param work The work.
     * @param <T> The result type.
     * @return The result of the work.
     */
    public static <T> T withLock(Object key, Supplier<T> work)
    {
        ReentrantLock lock = forKey(key);
        lock.lock();
        try
        {
            return work.get();
        }
        finally
        {
            lock.unlock();
        }
    }

    /**
     * Runs work while holding the lock of an entity.
     *
     * @param key The entity's key.
     * @param work The work.
     */
    public static void withLock(Object key, Runnable work)
    {
        withLock(key, () ->
        {
            work.run();
            return null;
        });
    }

    /**
     * Returns the lock of an entity.
     *
     * @param key The entity's key.
     * @return The lock.
     */
    public static ReentrantLock forKey(Object key)
    {
        int hash = key.hashCode();
        return LOCKS[((hash ^ (hash >>> 16)) & 0x7fffffff) % STRIPES];
    }
}
