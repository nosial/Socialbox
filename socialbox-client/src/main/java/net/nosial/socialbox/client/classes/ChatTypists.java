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

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ChatTypists
{
    private static final long MESSAGE_SLACK = 2_000;
    private final Map<String, Map<PeerAddress, Typing>> chats = new ConcurrentHashMap<>();

    /**
     * Immutable timing state for a typing signal in a chat.
     * <p>
     * Captures when the signal began and when it should be considered expired, allowing
     * typing indicators to be ordered, removed, and refreshed at the appropriate time.
     */
    private record Typing(long since, long expires)
    {
    }

    /**
     * Records a typing signal.
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @param who Who types.
     * @param ttl How long the signal holds (ms).
     * @return True if the account was not typing before.
     */
    public boolean typing(String chat, PeerAddress who, long ttl)
    {
        long now = System.currentTimeMillis();
        Map<PeerAddress, Typing> typists = this.chats.computeIfAbsent(chat, key -> new ConcurrentHashMap<>());
        Typing previous = typists.get(who);
        boolean started = previous == null || previous.expires() <= now;
        typists.put(who, new Typing(started ? now : previous.since(), now + ttl));
        return started;
    }

    /**
     * Ends an account's typing because a message of its own arrived, unless the message is older than the typing.
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @param who The message's author.
     * @param time The message's time (ms).
     * @return True if a typist was removed.
     */
    public boolean stopped(String chat, PeerAddress who, long time)
    {
        Map<PeerAddress, Typing> typists = this.chats.get(chat);
        if(typists == null || who == null)
        {
            return false;
        }

        Typing typing = typists.get(who);
        return typing != null && time >= typing.since() - MESSAGE_SLACK && typists.remove(who, typing);
    }

    /**
     * Returns who types in a chat now, in the order they started; those whose signal expired are forgotten.
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @return The typists.
     */
    public List<PeerAddress> typists(String chat)
    {
        Map<PeerAddress, Typing> typists = this.chats.get(chat);
        if(typists == null)
        {
            return List.of();
        }

        long now = System.currentTimeMillis();
        typists.values().removeIf(typing -> typing.expires() <= now);
        if(typists.isEmpty())
        {
            this.chats.remove(chat, typists);
            return List.of();
        }

        List<Map.Entry<PeerAddress, Typing>> entries = new ArrayList<>(typists.entrySet());
        entries.sort(Comparator.comparingLong(entry -> entry.getValue().since()));
        return entries.stream().map(Map.Entry::getKey).toList();
    }
}
