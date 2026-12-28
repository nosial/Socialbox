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

package net.nosial.socialbox.client.objects.notifications;

import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.inbox.NotificationContent;

import java.util.UUID;
import java.util.List;

/**
 * One notification, which is an {@code inbox.notification} message of the mailbox or an {@code inbox.alert} held for the
 * account's devices, opened and checked like any message.
 *
 * @param entry The mailbox entry.
 * @param content The notification, null if its body did not open or does not match what the sender signed.
 * @param read Whether one of the account's sessions marked it read.
 */
public record NotificationEntry(MailboxEntry entry, NotificationContent content, boolean read)
{
    /**
     * Returns the accounts the notification is about, as the sender gave them.
     *
     * @return The accounts, newest first.
     */
    public List<PeerAddress> participants()
    {
        return this.content == null ? List.of() : this.content.participants();
    }

    /**
     * Returns the message's id as text.
     *
     * @return The id.
     */
    public String id()
    {
        return String.valueOf(this.entry.summary().messageUuid());
    }


    /**
     * Returns whether it is a device alert, which is dismissed instead of filed.
     *
     * @return True for an alert.
     */
    public boolean isAlert()
    {
        return this.entry.summary().type() == InboxMessageType.ALERT;
    }
    /**
     * Returns the thread the notification stacks under.
     *
     * @return The 16 byte thread id.
     */
    public UUID threadUuid()
    {
        return this.entry.summary().threadUuid();
    }

    /**
     * Returns the sender, which is {@code host@domain} for a server, or a bot account.
     *
     * @return The sender.
     */
    public PeerAddress sender()
    {
        return this.entry.stamp().sender();
    }

    /**
     * Returns when it was sent (ms).
     *
     * @return The time.
     */
    public long time()
    {
        return this.entry.summary().time();
    }

    /**
     * Returns whether it is genuine, which means it verified like any message and its content opened and is well
     * formed.
     *
     * @return True if verified.
     */
    public boolean isVerified()
    {
        return this.content != null && this.entry.verification().isVerified();
    }
}
