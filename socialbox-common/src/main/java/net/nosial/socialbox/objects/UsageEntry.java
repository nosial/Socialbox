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

/**
 * How much of one quota is used, the account's sync store, its files (and, below them, what it uploaded
 * into each space), its mailbox and direct chat relay, the pictures a bot shows with aliases, and the spaces it owns. A limit of 0 means the entry counts
 * toward another one (an account's uploads into a space count toward its files).
 *
 * @param scope What is counted: {@code sync}, {@code files}, {@code inbox}, {@code direct}, {@code pictures}, a space's address, or
 *              {@code files/<container>} for the account's own uploads into a container.
 * @param bytes The bytes used.
 * @param bytesLimit The byte limit, 0 if none of its own.
 * @param items The items used (records, files, messages), 0 where not counted.
 * @param itemsLimit The item limit, 0 if none of its own.
 */
public record UsageEntry(String scope, long bytes, long bytesLimit, long items, long itemsLimit)
{
}
