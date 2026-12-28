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

package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

import java.nio.file.Path;
import java.util.List;

/**
 * The {@code plugins} section. It names the directory the server looks for plugin jars in and the plugins it loads, in
 * the order their handlers run. Each plugin keeps its own settings under {@code plugins.<name>}.
 *
 * @param directory The directory of the plugin jars.
 * @param enabled The names of the plugins to load, in order.
 */
public record PluginsConfiguration(Path directory, List<String> enabled)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static PluginsConfiguration load()
    {
        return new PluginsConfiguration(Path.of(Configuration.getString("plugins.directory")), Configuration.getList("plugins.enabled"));
    }
}
