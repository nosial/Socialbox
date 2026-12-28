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

package net.nosial.socialbox.objects.portable;

import net.nosial.socialbox.objects.files.FileReference;

/**
 * An attachment carried inside a portable file, so the file stands on its own.
 *
 * @param reference The attachment's reference, as the content names it.
 * @param data Its plaintext.
 */
public record EmbeddedFile(FileReference reference, byte[] data)
{
    /**
     * Returns whether the data has the reference's size.
     *
     * @return True if it does.
     */
    public boolean isWellFormed()
    {
        return this.reference != null && this.data != null && this.data.length == this.reference.size();
    }
}
