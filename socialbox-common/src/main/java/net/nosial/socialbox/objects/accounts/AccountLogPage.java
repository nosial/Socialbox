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

package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.objects.transparency.TransparencyProof;

import java.util.List;

/**
 * A page of an account log, the result of {@code accountsGetLog}.
 *
 * @param entries The entries, oldest first.
 * @param receipts The override receipts that name one of the entries. Each is the proof the account's home server made of the
 *                 log's new head when it took an override.
 */
public record AccountLogPage(List<AccountLogEntry> entries, List<TransparencyProof> receipts)
{
    public static final int MAX_RECEIPTS = 16;

    /**
     * Normalizes the lists.
     */
    public AccountLogPage
    {
        entries = entries == null ? List.of() : List.copyOf(entries);
        receipts = receipts == null ? List.of() : List.copyOf(receipts);
    }
}
