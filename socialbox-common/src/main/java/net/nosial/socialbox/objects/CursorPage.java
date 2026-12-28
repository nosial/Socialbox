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

package net.nosial.socialbox.objects;

import java.util.List;
import java.util.function.ToLongFunction;

public record CursorPage<T>(List<T> items, long cursor, boolean more, boolean reset)
{
    /**
     * Builds a page from rows fetched with one row more than the page size, which tells whether more follow.
     *
     * @param rows The rows, up to {@code size + 1}, oldest first.
     * @param after The requested cursor.
     * @param size The page size.
     * @param position The position (cursor value) of an item.
     * @param <T> The item type.
     * @return The page.
     */
    public static <T> CursorPage<T> of(List<T> rows, long after, int size, ToLongFunction<T> position)
    {
        boolean more = rows.size() > size;
        List<T> items = List.copyOf(more ? rows.subList(0, size) : rows);
        return new CursorPage<>(items, items.isEmpty() ? after : position.applyAsLong(items.getLast()), more, false);
    }

    /**
     * Builds a page as {@link #of(List, long, int, ToLongFunction)} does, ending it early once its items' bytes would
     * pass a budget, so an answer stays within the frame limit. It always keeps the first item.
     *
     * @param rows The rows, up to {@code size + 1}, oldest first.
     * @param after The requested cursor.
     * @param size The page size.
     * @param position The position (cursor value) of an item.
     * @param bytes The size of an item.
     * @param maxBytes The most bytes the page's items may add up to.
     * @param <T> The item type.
     * @return The page.
     */
    public static <T> CursorPage<T> of(List<T> rows, long after, int size, ToLongFunction<T> position, ToLongFunction<T> bytes, long maxBytes)
    {
        int fits = fitting(rows, Math.min(rows.size(), size), bytes, maxBytes, true);
        return fits < Math.min(rows.size(), size) ? of(rows.subList(0, fits + 1), after, fits, position) : of(rows, after, size, position);
    }

    /**
     * Returns how many of the first items fit in a byte budget.
     *
     * @param items The items.
     * @param count How many to consider.
     * @param bytes The size of an item.
     * @param maxBytes The budget.
     * @param keepFirst Whether the first item counts as fitting whatever its size, so a page always moves on.
     * @param <T> The item type.
     * @return How many fit.
     */
    public static <T> int fitting(List<T> items, int count, ToLongFunction<T> bytes, long maxBytes, boolean keepFirst)
    {
        long total = 0;
        for(int i = 0; i < count; i++)
        {
            total += bytes.applyAsLong(items.get(i));
            if((i > 0 || !keepFirst) && total > maxBytes)
            {
                return i;
            }
        }

        return count;
    }
}
