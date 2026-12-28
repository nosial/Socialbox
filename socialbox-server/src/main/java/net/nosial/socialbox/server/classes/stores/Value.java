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

package net.nosial.socialbox.server.classes.stores;

sealed interface Value
{
    /**
     * Returns the value's size in bytes.
     *
     * @return The size.
     */
    int length();

    /**
     * A value kept in memory.
     *
     * @param bytes The bytes.
     */
    record Inline(byte[] bytes) implements Value
    {
        @Override
        public int length()
        {
            return this.bytes.length;
        }
    }

    /**
     * A value kept in a segment file.
     *
     * @param segment The segment number.
     * @param offset The offset in the segment.
     * @param length The length.
     */
    record Spilled(int segment, long offset, int length) implements Value
    {
    }
}
