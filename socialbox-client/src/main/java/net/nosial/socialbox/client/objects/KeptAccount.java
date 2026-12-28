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

package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.transparency.TransparencyProof;

import java.util.List;

/**
 * What a device keeps beside its history so the identity file opens it without any server ({@code account.sbx}). The log is
 * signed and the box is sealed to the account key, so the file itself is not locked.
 *
 * @param entries The account's log from the genesis on.
 * @param receipts The override receipts of the log, so a move does not lose them when the server is gone.
 * @param box The newest root and vault secrets this device held, with the chain to the older ones. Null if it held none.
 */
public record KeptAccount(List<AccountLogEntry> entries, List<TransparencyProof> receipts, KeyBox box)
{
    /**
     * Normalizes missing receipts to none.
     */
    public KeptAccount
    {
        receipts = receipts == null ? List.of() : List.copyOf(receipts);
    }
}
