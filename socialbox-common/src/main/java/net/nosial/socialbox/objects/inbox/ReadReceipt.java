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

package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.classes.Uuids;

import java.util.UUID;

/**
 * The content of an {@code inbox.receipt} message, which tells the sender of mail that asked for one that a recipient
 * read it. A client sends one only when its user agrees.
 *
 * @param messageUuid The message read.
 * @param read When it was read (ms).
 */
public record ReadReceipt(UUID messageUuid, long read)
{
    /**
     * Returns whether the receipt is well formed.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return Uuids.isValid(this.messageUuid) && this.read > 0;
    }
}
