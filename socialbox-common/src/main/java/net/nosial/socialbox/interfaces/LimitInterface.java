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

public interface LimitInterface extends NamedEnumInterface
{
    /**
     * Returns the smallest value allowed.
     *
     * @return The minimum.
     */
    long getMinimum();

    /**
     * Returns the largest value allowed.
     *
     * @return The maximum.
     */
    long getMaximum();

    /**
     * Returns the value used when none is configured or advertised.
     *
     * @return The default.
     */
    long getDefault();

    /**
     * Returns whether a value is within the bounds.
     *
     * @param value The value.
     * @return True if allowed.
     */
    default boolean isWithinBounds(long value)
    {
        return value >= this.getMinimum() && value <= this.getMaximum();
    }

    /**
     * Clamps a value into the bounds.
     *
     * @param value The value.
     * @return The clamped value.
     */
    default long clamp(long value)
    {
        return Math.clamp(value, this.getMinimum(), this.getMaximum());
    }
}
