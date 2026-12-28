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

package net.nosial.socialbox.interfaces;

public interface EncodedInterface
{
    /**
     * Returns the bytes this content was read from.
     *
     * @return The bytes, null for content made here.
     */
    byte[] encoded();

    /**
     * Returns this content with the bytes it was read from.
     *
     * @param bytes The bytes.
     * @return The content.
     */
    EncodedInterface withEncoded(byte[] bytes);
}
