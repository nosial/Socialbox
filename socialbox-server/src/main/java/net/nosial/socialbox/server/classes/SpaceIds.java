package net.nosial.socialbox.server.classes;

import com.github.benmanes.caffeine.cache.Cache;

public final class SpaceIds
{
    public static final long NONE = -1;
    private static final Cache<String, Long> IDS = Caches.createIdle();

    /**
     * Returns a space's id.
     *
     * @param table The space's table ({@code boards}, {@code chats} or {@code spaces}); never user input.
     * @param address The space's address.
     * @return The id, {@link #NONE} if the space does not exist.
     */
    public static long of(String table, Object address)
    {
        String key = table + ":" + address;
        Long cached = IDS.getIfPresent(key);
        if(cached != null)
        {
            return cached;
        }

        Long id = DatabaseConnection.queryOne("SELECT id FROM " + table + " WHERE address=?", resultSet -> resultSet.getLong(1), address.toString());
        if(id == null)
        {
            return NONE;
        }

        DatabaseConnection.afterCommit(() -> IDS.put(key, id));
        return id;
    }

    /**
     * Forgets a space's id once its row is deleted, so a space made later at the same address gets its own id.
     *
     * @param table The space's table.
     * @param address The space's address.
     */
    public static void forget(String table, Object address)
    {
        DatabaseConnection.afterCommit(() -> IDS.invalidate(table + ":" + address));
    }
}
