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

package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.inbox.InboxStamp;
import net.nosial.socialbox.objects.inbox.MessageSummary;

/**
 * A mailbox item as this client sees it: the server's item, its opened summary and stamp, and how it verified.
 *
 * @param item The server's item.
 * @param summary The opened summary, null if it did not open.
 * @param stamp The sender's stamp, null if it did not open.
 * @param messageKey The message key, null if it did not open.
 * @param verification How it verified.
 */
public record MailboxEntry(InboxItem item, MessageSummary summary, InboxStamp stamp, byte[] messageKey, MessageVerification verification)
{
    /**
     * Returns the name of the item's state record: the hexadecimal delivery id.
     *
     * @return The name.
     */
    public String stateName()
    {
        return String.valueOf(this.item.deliveryUuid());
    }
}
