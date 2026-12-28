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

import java.util.List;

/**
 * What a {@code accountsRequestCleanup} freed, and the account's usage afterwards.
 *
 * @param freed What each scope cleaned up freed, one entry per scope asked for.
 * @param usage The account's usage after the cleanup, as {@code accountsGetUsage} reports it.
 */
public record CleanupResult(List<Freed> freed, List<UsageEntry> usage)
{
    /**
     * What one scope freed.
     *
     * @param scope The scope ({@code inbox}, {@code direct}, {@code sync}, {@code files}).
     * @param bytes The bytes freed from the scope's quota.
     * @param items The items removed (messages, events, tombstones, files).
     */
    public record Freed(String scope, long bytes, long items)
    {
    }
}
