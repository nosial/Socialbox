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
import net.nosial.socialbox.server.enums.DatabaseTable;

public final class SpaceIds
{
    public static final long NONE = -1;
    private static final Cache<String, Long> IDS = Caches.createIdle();

    /**
     * Returns a space's id.
     *
     * @param table The space's table, one of boards, chats and spaces.
     * @param address The space's address.
     * @return The id, {@link #NONE} if the space does not exist.
     */
    public static long of(DatabaseTable table, Object address)
    {
        String key = table + ":" + address;
        Long cached = IDS.getIfPresent(key);
        if(cached != null)
        {
            return cached;
        }

        Long id = DatabaseConnection.queryOne("SELECT id FROM " + table.getTableName() + " WHERE address=?", resultSet -> resultSet.getLong(1), address);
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
    public static void forget(DatabaseTable table, Object address)
    {
        DatabaseConnection.afterCommit(() -> IDS.invalidate(table + ":" + address));
    }
}
