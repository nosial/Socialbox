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

public record Page<T>(List<T> items, int page, boolean more)
{
    /**
     * Builds a page from rows fetched with one row more than the page size, which tells whether more follow.
     *
     * @param rows The rows, up to {@code size + 1}.
     * @param page The page number.
     * @param size The page size.
     * @param <T> The item type.
     * @return The page.
     */
    public static <T> Page<T> of(List<T> rows, int page, int size)
    {
        boolean more = rows.size() > size;
        return new Page<>(List.copyOf(more ? rows.subList(0, size) : rows), page, more);
    }
}
