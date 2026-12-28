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

package net.nosial.socialbox.files.archive;

/**
 * A blob that belongs to an archive record: a BLOB section of one of the archive's parts.
 *
 * @param name The blob's name.
 * @param contentType Its content type, may be null.
 * @param size Its size.
 * @param part The part it is in.
 * @param offset The offset of its section.
 */
public record BlobReference(String name, String contentType, long size, int part, long offset)
{
}
