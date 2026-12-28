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

package net.nosial.socialbox.client.objects.chats;

import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.DirectChat;

import java.util.UUID;
import java.util.List;
import java.util.Map;

/**
 * A direct chat as this device holds it: the chat, its messages folded (oldest first), and the message each
 * participant read last.
 *
 * @param chat The chat.
 * @param messages The messages.
 * @param read The read markers by account.
 */
public record DirectChatView(DirectChat chat, List<ChatMessageView> messages, Map<PeerAddress, UUID> read)
{
    /**
     * Returns the alias the chat shows as its other side, with the name and picture of the newest message that speaks
     * for it. Clients always show the bot with it.
     *
     * @return The alias, null for a chat with no alias.
     */
    public Alias alias()
    {
        Alias alias = this.chat.alias();
        if(alias == null)
        {
            return null;
        }

        return this.messages.reversed().stream().map(message -> message.content() == null ? null : message.content().alias())
                .filter(shown -> shown != null && Alias.isSame(shown, alias)).findFirst().orElse(alias);
    }
}
