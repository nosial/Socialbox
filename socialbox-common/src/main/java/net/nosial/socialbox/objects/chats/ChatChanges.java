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

package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.objects.addresses.ChatAddress;

import java.util.List;

/**
 * What changed in a public group chat after a cursor, as log entries and messages (service messages among them) new or changed
 * (edited, deleted, reacted to), oldest change first.
 *
 * @param chat The chat.
 * @param entries The log entries.
 * @param messages The messages.
 * @param cursor Where to continue.
 * @param more Whether more is waiting.
 */
public record ChatChanges(ChatAddress chat, List<ChatEntry> entries, List<ChatMessageView> messages, long cursor, boolean more)
{
    /**
     * Normalizes the lists.
     */
    public ChatChanges
    {
        entries = entries == null ? List.of() : List.copyOf(entries);
        messages = messages == null ? List.of() : List.copyOf(messages);
    }

    /**
     * Returns whether nothing changed.
     *
     * @return True if there are no entries or messages.
     */
    public boolean isEmpty()
    {
        return this.entries.isEmpty() && this.messages.isEmpty();
    }
}
