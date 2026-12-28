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

package net.nosial.socialbox.objects.management;

import java.util.List;

/**
 * How a server is doing. It names no account.
 *
 * @param version The version of the server's software.
 * @param started When it started, in milliseconds.
 * @param databaseLatency How long the database took to answer, in milliseconds.
 * @param storeBytes The memory its store of transient data holds.
 * @param memoryUsed The heap memory in use, in bytes.
 * @param memoryMax The heap memory it may use, in bytes.
 * @param diskFree The free bytes of the disk its store is on.
 * @param diskTotal The size of that disk in bytes.
 * @param connections The open connections.
 * @param deliveries What waits for other domains, most first.
 * @param changedDomains The domains it refuses because none of their known keys vouches for their new ones.
 */
public record ManagementStatus(String version, long started, long databaseLatency, long storeBytes, long memoryUsed, long memoryMax, long diskFree,
                               long diskTotal, long connections, List<ManagementDeliveries> deliveries, List<String> changedDomains)
{
}
