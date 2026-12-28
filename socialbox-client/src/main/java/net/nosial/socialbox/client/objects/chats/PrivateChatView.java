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

import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;

import java.util.List;
import java.util.Map;

/**
 * A private group chat as its members see it. It holds the state its sealed log replays to, the messages the rules
 * allow, folded (edits, deletions, reactions), with the service messages its members' signed log entries make among them,
 * oldest first.
 *
 * @param state The state.
 * @param messages The messages.
 * @param services What each service message says, by its position.
 */
public record PrivateChatView(ChatState state, List<ChatMessageView> messages, Map<Long, List<ChatServiceMessage>> services)
{
    public PrivateChatView
    {
        messages = messages == null ? List.of() : List.copyOf(messages);
        services = services == null ? Map.of() : Map.copyOf(services);
    }
}
