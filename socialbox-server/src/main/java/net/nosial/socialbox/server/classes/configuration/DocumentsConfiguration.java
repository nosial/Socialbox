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

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The {@code documents} section.
 *
 * @param path The directory with this server's own terms of service, privacy policy and community guidelines, null to
 *             serve the bundled ones.
 */
public record DocumentsConfiguration(Path path)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static DocumentsConfiguration load()
    {
        String path = Configuration.getString("documents.path");
        if(!path.isEmpty() && !Files.isDirectory(Path.of(path)))
        {
            // People would accept the bundled texts, which are not this server's
            throw new IllegalStateException("documents.path is not a directory");
        }

        return new DocumentsConfiguration(path.isEmpty() ? null : Path.of(path));
    }
}
