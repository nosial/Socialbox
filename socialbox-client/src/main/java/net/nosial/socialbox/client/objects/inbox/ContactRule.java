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

import java.util.UUID;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;

/**
 * What the account does with one sender's messages, a record of the sealed {@code inbox.preferences} collection named
 * {@code contact:<address>}. Blocks are enforced by the account's own sessions. The recipient's server never learns who
 * sent a message, so it could not enforce them, and never learns them either. The first session that opens a blocked
 * message's summary deletes it for good; since every session applies the same synced rules, they all agree.
 *
 * @param address The sender.
 * @param blockedCategories The categories of messages from it that are deleted on arrival.
 * @param folderUuid The folder its other messages are filed in, null for the category's folder.
 */
public record ContactRule(PeerAddress address, List<InboxCategory> blockedCategories, UUID folderUuid)
{
    /**
     * Normalizes the list.
     */
    public ContactRule
    {
        blockedCategories = blockedCategories == null ? List.of() : List.copyOf(blockedCategories);
    }

    /**
     * Returns whether a category of message from this sender is blocked.
     *
     * @param category The category.
     * @return True if blocked.
     */
    public boolean blocks(InboxCategory category)
    {
        return this.blockedCategories.contains(category);
    }

    /**
     * Returns whether the rule does nothing, so it can be removed.
     *
     * @return True if empty.
     */
    public boolean isEmpty()
    {
        return this.blockedCategories.isEmpty() && this.folderUuid == null;
    }
}
