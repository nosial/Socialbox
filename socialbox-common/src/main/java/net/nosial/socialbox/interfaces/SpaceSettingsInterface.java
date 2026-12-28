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

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.spaces.SpacePropertyName;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.spaces.SpaceProperty;

import java.util.List;

public interface SpaceSettingsInterface
{
    /**
     * Returns the space's Auto Cleanup, how long its content is kept (ms), 0 for forever.
     *
     * @return The cleanup.
     */
    long cleanup();

    /**
     * Returns whether the settings are well formed and within the protocol's limits.
     *
     * @return True if valid.
     */
    boolean isValid();

    /**
     * Returns what people read of the space, such as its title and its topic.
     *
     * @return The properties, in order.
     */
    List<SpaceProperty> properties();

    /**
     * Returns one property.
     *
     * @param name The property.
     * @return Its value, null if not set.
     */
    default String property(SpacePropertyName name)
    {
        return SpaceProperty.get(this.properties(), name);
    }

    /**
     * Returns the title.
     *
     * @return The title.
     */
    default String title()
    {
        return this.property(SpacePropertyName.TITLE);
    }

    /**
     * Returns the description.
     *
     * @return The description, null if none.
     */
    default String description()
    {
        return this.property(SpacePropertyName.DESCRIPTION);
    }

    /**
     * Returns the space's picture.
     *
     * @return The picture, null if none.
     */
    Picture picture();

    /**
     * Returns whether accounts of other servers may take part.
     *
     * @return True if remote accounts are allowed.
     */
    boolean remote();

    /**
     * Writes the settings' signed bytes.
     *
     * @param writer The writer.
     * @return The writer.
     */
    LpWriter writeTo(LpWriter writer);
}
