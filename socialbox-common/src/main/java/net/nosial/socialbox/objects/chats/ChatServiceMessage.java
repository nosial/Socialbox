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

import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.chats.ChatRosterEventType;
import net.nosial.socialbox.enums.chats.ChatServiceType;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.spaces.SpaceProperty;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * What a service message of a group chat says, read from its signed source ({@link ChatService}). It holds a type, the
 * accounts involved and the values that changed, and never a sentence, so every client words it in its own language and
 * can link every account it names.
 *
 * @param type What happened.
 * @param actor Who did it, null where the {@code peers} acted for themselves (joins and leaves).
 * @param peers The accounts it happened to, or those who joined or left.
 * @param role The role given or offered, null if none.
 * @param properties The properties a settings change changed, with their new values, null for a removed one.
 * @param picture Whether a settings change changed the display picture.
 * @param messageUuid The message acted on (pins, removals), null if none.
 * @param until When a ban or mute ends (ms), 0 for never.
 * @param time When it happened (ms).
 */
public record ChatServiceMessage(ChatServiceType type, PeerAddress actor, List<PeerAddress> peers, SpaceRole role, List<SpaceProperty> properties, boolean picture, UUID messageUuid, long until, long time)
{
    /**
     * Normalizes the lists.
     */
    public ChatServiceMessage
    {
        peers = peers == null ? List.of() : List.copyOf(peers);
        properties = properties == null ? List.of() : List.copyOf(properties);
    }

    /**
     * Returns whether log entries of a type make a service message. Rekeys, purges and withdrawn or declined invitations
     * make none.
     *
     * @param type The type.
     * @return True if they do.
     */
    public static boolean isMadeBy(ChatEntryType type)
    {
        return switch(type)
        {
            case CREATE, SETTINGS, INVITE, JOIN, LEAVE, ROLE, TRANSFER, BAN, UNBAN, MUTE, UNMUTE, PIN, UNPIN, REMOVE_MESSAGE, RESTORE_MESSAGE, DELETE -> true;
            default -> false;
        };
    }

    /**
     * Returns the service message a log entry makes.
     *
     * @param entry The entry, already checked.
     * @param before The state before it, which tells what a settings change changed.
     * @return The service message, null for entries that make none.
     */
    public static ChatServiceMessage of(ChatEntry entry, ChatState before)
    {
        if(!isMadeBy(entry.type()))
        {
            return null;
        }

        return switch(entry.type())
        {
            case CREATE -> make(entry, ChatServiceType.CREATED, null);
            case SETTINGS ->
            {
                ChatSettings previous = before.getSettings();
                ChatSettings next = entry.settings();
                yield new ChatServiceMessage(ChatServiceType.SETTINGS_CHANGED, entry.actor(), null, null,
                        SpaceProperty.changes(previous.properties(), next.properties()), !Objects.equals(previous.picture(), next.picture()), null, 0, entry.time());
            }
            case INVITE -> make(entry, ChatServiceType.INVITED, entry.role());
            case JOIN -> roster(ChatServiceType.JOINED, List.of(entry.actor()), entry.time());
            case LEAVE -> roster(ChatServiceType.LEFT, List.of(entry.actor()), entry.time());
            case ROLE -> make(entry, entry.role() == SpaceRole.VISITOR ? ChatServiceType.KICKED : entry.role() == SpaceRole.ADMIN ? ChatServiceType.PROMOTED :
                    ChatServiceType.DEMOTED, entry.role());
            case TRANSFER -> make(entry, ChatServiceType.TRANSFERRED, null);
            case BAN -> make(entry, ChatServiceType.BANNED, null);
            case UNBAN -> make(entry, ChatServiceType.UNBANNED, null);
            case MUTE -> make(entry, ChatServiceType.MUTED, null);
            case UNMUTE -> make(entry, ChatServiceType.UNMUTED, null);
            case PIN -> make(entry, ChatServiceType.PINNED, null);
            case UNPIN -> make(entry, ChatServiceType.UNPINNED, null);
            case REMOVE_MESSAGE -> make(entry, ChatServiceType.MESSAGE_REMOVED, null);
            case RESTORE_MESSAGE -> make(entry, ChatServiceType.MESSAGE_RESTORED, null);
            case DELETE -> make(entry, ChatServiceType.DELETED, null);
            default -> null;
        };
    }

    /**
     * Returns what a roster batch tells, one service message for each run of joins or of leaves.
     *
     * @param batch The batch, already checked against the origin's host keys.
     * @return The service messages, oldest first; changes of an unknown type are left out.
     */
    public static List<ChatServiceMessage> of(ChatRosterBatch batch)
    {
        List<ChatServiceMessage> made = new ArrayList<>(2);
        List<PeerAddress> run = new ArrayList<>();
        ChatServiceType running = null;
        long time = 0;
        for(ChatRosterChange change : batch.changes())
        {
            ChatServiceType type = change.type() == ChatRosterEventType.JOIN ? ChatServiceType.JOINED : change.type() == ChatRosterEventType.LEAVE ?
                    ChatServiceType.LEFT : null;
            if(type == null)
            {
                continue;
            }

            if(running != null && type != running)
            {
                made.add(roster(running, run, time));
                run.clear();
            }

            running = type;
            time = change.time();
            run.add(change.account());
        }

        if(running != null)
        {
            made.add(roster(running, run, time));
        }

        return made;
    }

    /**
     * Creates a roster service message for the specified roster change type, affected peers, and time.
     *
     * @param type The service message type, typically a join or leave roster change.
     * @param peers The peers affected by the roster change.
     * @param time The time of the roster change.
     * @return The roster service message.
     */
    private static ChatServiceMessage roster(ChatServiceType type, List<PeerAddress> peers, long time)
    {
        return new ChatServiceMessage(type, null, peers, null, null, false, null, 0, time);
    }

    /**
     * Creates a service message from a chat entry, using the entry actor, optional target, message UUID,
     * expiration time, and timestamp.
     *
     * @param entry The chat entry to convert.
     * @param type The service message type.
     * @param role The role associated with the service message.
     * @return The created service message.
     */
    private static ChatServiceMessage make(ChatEntry entry, ChatServiceType type, SpaceRole role)
    {
        return new ChatServiceMessage(type, entry.actor(), entry.target() == null ? null : List.of(entry.target()), role, null, false, entry.messageUuid(),
                entry.until(), entry.time());
    }
}
