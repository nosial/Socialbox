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

/**
 * The {@code files} section, which sets where file chunks are stored and the local, unpublished protections of the
 * data plane.
 * Sizes, quotas and the per-account transfer cap are in {@link LimitsConfiguration}.
 *
 * @param storagePath The directory chunks are stored in.
 * @param maxTransfersPerAddress The most data plane requests one network address may have running at once.
 * @param accessCacheTtl How long a positive access decision is cached, in milliseconds. Revocations and deletions on
 *                       this server invalidate it at once; the TTL only bounds how long a decision may live at all.
 */
public record FilesConfiguration(Path storagePath, int maxTransfersPerAddress, long accessCacheTtl)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static FilesConfiguration load()
    {
        return new FilesConfiguration(Path.of(Configuration.getString("files.storage_path")).toAbsolutePath(),
                Configuration.getInt("files.max_transfers_per_address", 1, Integer.MAX_VALUE),
                Configuration.getLong("files.access_cache_ttl", 0, 60_000));
    }
}
