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

package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.annotations.Param;

/**
 * The paging parameters of a listing ordered by something other than arrival, which are {@code page} (from 1) and
 * {@code limit}. Parameter records include it as a component without {@link Param}, and its parameters travel beside
 * the record's own.
 *
 * @param page The page number, 1 if absent.
 * @param limit The page size, the server's page limit if absent.
 */
public record PageQuery(@Param(value = "page", required = false, min = 1, max = Integer.MAX_VALUE) Integer page,
                        @Param(value = "limit", required = false, min = 1, max = Integer.MAX_VALUE) Integer limit)
{
    /**
     * Returns the page number.
     *
     * @return The page number, at least 1.
     */
    public int number()
    {
        return this.page == null ? 1 : this.page;
    }
}
