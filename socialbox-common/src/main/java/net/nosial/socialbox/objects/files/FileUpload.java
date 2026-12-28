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

package net.nosial.socialbox.objects.files;

import net.nosial.socialbox.objects.transfer.Transfer;

import java.util.List;

/**
 * An upload in progress, with the file, an upload transfer, and the chunks still missing.
 *
 * @param file The file.
 * @param transfer The upload transfer; chunks are written with {@code PUT /data}.
 * @param missing The indexes of missing chunks, lowest first, at most a page of them.
 * @param missingCount How many chunks are missing in total.
 */
public record FileUpload(FileInfo file, Transfer transfer, List<Long> missing, long missingCount)
{
}
