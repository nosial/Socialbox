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
