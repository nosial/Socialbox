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

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;
import java.util.List;

/**
 * The notifications of one thread of one sender, newest first. This is how clients show notifications, so a busy
 * discussion is one stack rather than many messages.
 *
 * @param threadUuid The thread (16 bytes).
 * @param sender The sender.
 * @param entries The notifications, newest first.
 * @param muted Whether the account unsubscribed from the thread.
 */
public record NotificationStack(UUID threadUuid, PeerAddress sender, List<NotificationEntry> entries, boolean muted)
{
    /**
     * Returns the newest notification, which the stack shows.
     *
     * @return The newest notification.
     */
    public NotificationEntry latest()
    {
        return this.entries.getFirst();
    }

    /**
     * Returns how many notifications of the stack are unread.
     *
     * @return The count.
     */
    public long unread()
    {
        return this.entries.stream().filter(entry -> !entry.read()).count();
    }

    /**
     * Returns the stack's key, made of sender and thread.
     *
     * @return The key.
     */
    public String key()
    {
        return this.sender + "/" + this.threadUuid;
    }
}
