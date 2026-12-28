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

import net.nosial.socialbox.classes.Validate;
import java.util.UUID;

/**
 * A folder of the account's own organizing: inbox folders ({@code inbox.folders}) and file folders
 * ({@code files.folders}) are the same object, kept in sealed sync records no server can read. Folders nest to any
 * depth up to {@link net.nosial.socialbox.classes.FolderTree#MAX_DEPTH}; standard folders may hold custom ones.
 *
 * @param folderUuid The folder.
 * @param name Its name.
 * @param parentUuid The folder it is in, null at the top.
 * @param created When it was created (ms).
 * @param modified When it was last renamed or moved (ms).
 */
public record Folder(UUID folderUuid, String name, UUID parentUuid, long created, long modified)
{
    /**
     * The longest folder name.
     */
    public static final int MAX_NAME = 256;

    /**
     * Returns a copy renamed and moved.
     *
     * @param name The name.
     * @param parentUuid The parent, null for the top.
     * @return The copy.
     */
    public Folder with(String name, UUID parentUuid)
    {
        return new Folder(this.folderUuid, name, parentUuid, this.created, System.currentTimeMillis());
    }

    /**
     * Returns whether the folder has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.folderUuid != null && Validate.text(this.name, MAX_NAME) && this.name.codePoints().noneMatch(Character::isISOControl) && !this.folderUuid.equals(this.parentUuid);
    }
}
