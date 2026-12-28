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

import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.spaces.SpaceMembership;
import net.nosial.socialbox.objects.spaces.SpaceState;

import java.util.Set;

public final class ChatState extends SpaceState<ChatSettings, ChatEntry, ChatState>
{
    private ChatState(ChatAddress chat, ChatSettings settings, SpaceMembership membership, Set<String> pinned, Set<String> removed, boolean deleted,
                      long seq, byte[] hash, long time, long clock)
    {
        super(chat, settings, membership, pinned, removed, deleted, seq, hash, time, clock);
    }

    /**
     * Returns the state of a chat whose log is empty, nothing exists until its CREATE entry.
     *
     * @param chat The chat.
     * @return The state.
     */
    public static ChatState empty(ChatAddress chat)
    {
        return new ChatState(chat, null, SpaceMembership.EMPTY, Set.of(), Set.of(), false, -1, null, 0, 0);
    }

    @Override
    protected String check(ChatState at, ChatEntry entry)
    {
        return ChatRules.checkEntry(at, entry);
    }

    @Override
    protected boolean keepsMembers()
    {
        return this.isPrivate();
    }

    @Override
    protected ChatState next(ChatSettings settings, SpaceMembership membership, Set<String> pinned, Set<String> removed, boolean deleted, long seq,
                             byte[] hash, long time, long clock, ChatEntry entry)
    {
        return new ChatState((ChatAddress) this.space, settings, membership, pinned, removed, deleted, seq, hash, time, clock);
    }

    /**
     * Returns the chat.
     *
     * @return The chat.
     */
    public ChatAddress getChat()
    {
        return (ChatAddress) this.space;
    }
}
