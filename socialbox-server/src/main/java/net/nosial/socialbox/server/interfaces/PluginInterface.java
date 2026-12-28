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

package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.server.classes.PluginRegistry;

public interface PluginInterface
{
    /**
     * Returns the plugin's name, as {@code plugins.enabled} names it and as its settings are keyed
     * ({@code plugins.<name>.*}). Lowercase letters, digits and underscores.
     *
     * @return The name.
     */
    String getName();

    /**
     * Loads the plugin once at startup, after the database and stores are open and before the server accepts
     * connections. The plugin registers its handlers here; the registry refuses registrations after this returns.
     *
     * @param registry The registry.
     */
    void load(PluginRegistry registry);

    /**
     * Stops the plugin when the server stops, before the stores and the database close. Plugins stop in the reverse
     * order they were loaded in.
     */
    default void stop()
    {
    }
}
