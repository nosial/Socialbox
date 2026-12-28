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

import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatState;

import java.util.UUID;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ChatCache
{
    private final int capacity;
    private final Map<String, Folded> messages;
    private final Map<PeerAddress, UUID> read;
    private long cursor;

    /**
     * Creates an empty cache.
     *
     * @param capacity The most messages kept; the oldest are forgotten first.
     */
    public ChatCache(int capacity)
    {
        this.capacity = capacity;
        this.messages = new LinkedHashMap<>();
        this.read = new LinkedHashMap<>();
    }

    /**
     * A message as folded so far.
     */
    private static final class Folded
    {
        private final ChatMessage message;
        private final long seq;
        private AuthorStatus author;
        private ChatContent content;
        private ChatMessage edit;
        private boolean deleted;
        private final Map<PeerAddress, String> reactions = new LinkedHashMap<>();

        Folded(ChatMessage message, ChatContent content, long seq, AuthorStatus author)
        {
            this.message = message;
            this.content = content;
            this.seq = seq;
            this.author = author;
        }
    }

    /**
     * Returns what an event acts on, for the rules.
     *
     * @param messageUuid The target message.
     * @return The target, null if unknown.
     */
    public synchronized ChatRules.Target target(UUID messageUuid)
    {
        Folded folded = messageUuid == null ? null : this.messages.get(String.valueOf(messageUuid));
        return folded == null ? null : new ChatRules.Target(folded.message.author(), folded.message.type(), folded.deleted);
    }

    /**
     * Applies a checked event.
     *
     * @param message The signed message.
     * @param content Its content, may be null.
     * @param seq Its position in the chat's stream.
     * @param author What is known of its author. Without proof only a message is applied.
     */
    public synchronized void apply(ChatMessage message, ChatContent content, long seq, AuthorStatus author)
    {
        this.cursor = Math.max(this.cursor, seq);
        if(!author.isProven() && message.type() != ChatMessageType.MESSAGE)
        {
            return;
        }

        Folded target = message.targetUuid() == null ? null : this.messages.get(String.valueOf(message.targetUuid()));
        switch(message.type())
        {
            case MESSAGE ->
            {
                this.messages.putIfAbsent(String.valueOf(message.messageUuid()), new Folded(message, content, seq, author));
                while(this.messages.size() > this.capacity)
                {
                    this.messages.remove(this.messages.keySet().iterator().next());
                }
            }
            case EDIT ->
            {
                if(target != null && !target.deleted && target.message.author().equals(message.author()) &&
                        (target.edit == null || target.edit.time() <= message.time()))
                {
                    target.content = content;
                    target.edit = message;
                    target.author = AuthorStatus.weaker(target.author, author);
                }
            }
            case DELETE ->
            {
                if(target != null && target.message.author().equals(message.author()))
                {
                    target.deleted = true;
                    target.content = null;
                    target.edit = message;
                    target.reactions.clear();
                }
            }
            case REACTION ->
            {
                if(target != null && !target.deleted && content != null)
                {
                    if(content.reaction() == null || content.reaction().isEmpty())
                    {
                        target.reactions.remove(message.author());
                    }
                    else
                    {
                        target.reactions.put(message.author(), content.reaction());
                    }
                }
            }
            case READ -> this.read.put(message.author(), message.targetUuid());
            default ->
            {
            }
        }
    }

    /**
     * Returns the messages, oldest first, with what a group's log says about them (pins, removals).
     *
     * @param state The group's state, null for a direct chat.
     * @return The messages.
     */
    public synchronized List<ChatMessageView> views(ChatState state)
    {
        List<ChatMessageView> views = new ArrayList<>(this.messages.size());
        for(Folded folded : this.messages.values())
        {
            UUID id = folded.message.messageUuid();
            Map<String, Long> counts = new LinkedHashMap<>();
            folded.reactions.values().forEach(reaction -> counts.merge(reaction, 1L, Long::sum));
            boolean removed = state != null && state.isRemoved(id);
            views.add(new ChatMessageView(folded.message, removed ? null : folded.content, folded.edit, folded.seq, folded.deleted, removed,
                    state != null && state.isPinned(id), counts, folded.seq, false).withAuthor(folded.author));
        }

        views.sort(Comparator.comparingLong(ChatMessageView::seq));
        return views;
    }

    /**
     * Returns the message each participant marked read last (direct chats).
     *
     * @return The read markers by account.
     */
    public synchronized Map<PeerAddress, UUID> readMarkers()
    {
        return Map.copyOf(this.read);
    }

    /**
     * Returns the newest position applied.
     *
     * @return The position.
     */
    public synchronized long getCursor()
    {
        return this.cursor;
    }

    /**
     * Returns whether a message is known.
     *
     * @param messageUuid The message.
     * @return True if folded here.
     */
    public synchronized boolean contains(UUID messageUuid)
    {
        return this.messages.containsKey(String.valueOf(messageUuid));
    }

    /**
     * A folded message as an application stores it locally.
     *
     * @param message The signed message.
     * @param content Its newest content, null if deleted.
     * @param edit The newest edit or deletion, may be null.
     * @param seq Its position.
     * @param deleted Whether its author deleted it.
     * @param reactions Each account's reaction, by address.
     * @param author What was known of its author.
     */
    public record Archived(ChatMessage message, ChatContent content, ChatMessage edit, long seq, boolean deleted, Map<String, String> reactions, AuthorStatus author)
    {
    }

    /**
     * Everything the cache holds, for an application to store locally (for example sealed in its profile), since the
     * servers of end-to-end encrypted chats forget events once the account's devices stored them.
     *
     * @param messages The folded messages, oldest first.
     * @param read The read markers, by address.
     * @param cursor The newest position applied.
     */
    public record Snapshot(List<Archived> messages, Map<String, UUID> read, long cursor)
    {
    }

    /**
     * Returns what the cache holds.
     *
     * @return The snapshot.
     */
    public synchronized Snapshot export()
    {
        List<Archived> archived = new ArrayList<>(this.messages.size());
        for(Folded folded : this.messages.values())
        {
            Map<String, String> reactions = new LinkedHashMap<>();
            folded.reactions.forEach((author, reaction) -> reactions.put(author.toString(), reaction));
            archived.add(new Archived(folded.message, folded.content, folded.edit, folded.seq, folded.deleted, reactions, folded.author));
        }

        Map<String, UUID> read = new LinkedHashMap<>();
        this.read.forEach((author, messageUuid) -> read.put(author.toString(), messageUuid));
        return new Snapshot(archived, read, this.cursor);
    }

    /**
     * Adds what an application stored earlier. Messages already held are kept as they are.
     *
     * @param snapshot The snapshot.
     */
    public synchronized void restore(Snapshot snapshot)
    {
        if(snapshot == null)
        {
            return;
        }

        Map<String, Folded> merged = new LinkedHashMap<>();
        if(snapshot.messages() != null)
        {
            for(Archived archived : snapshot.messages())
            {
                if(archived == null || archived.message() == null || archived.author() == null)
                {
                    continue;
                }

                Folded folded = new Folded(archived.message(), archived.content(), archived.seq(), archived.author());
                folded.edit = archived.edit();
                folded.deleted = archived.deleted();
                if(archived.reactions() != null)
                {
                    archived.reactions().forEach((author, reaction) -> folded.reactions.put(PeerAddress.parse(author), reaction));
                }

                merged.put(String.valueOf(archived.message().messageUuid()), folded);
            }
        }

        merged.putAll(this.messages);
        this.messages.clear();
        merged.values().stream().sorted(Comparator.comparingLong(folded -> folded.seq)).forEach(folded ->
                this.messages.put(String.valueOf(folded.message.messageUuid()), folded));
        while(this.messages.size() > this.capacity)
        {
            this.messages.remove(this.messages.keySet().iterator().next());
        }

        if(snapshot.read() != null)
        {
            snapshot.read().forEach((author, messageUuid) -> this.read.putIfAbsent(PeerAddress.parse(author), messageUuid));
        }

        this.cursor = Math.max(this.cursor, snapshot.cursor());
    }

    /**
     * Returns whether a type of event changes the conversation (and so is applied here).
     *
     * @param type The type.
     * @return True for messages, edits, deletions, reactions and read markers.
     */
    public static boolean folds(ChatMessageType type)
    {
        return switch(type)
        {
            case MESSAGE, EDIT, DELETE, REACTION, READ -> true;
            default -> false;
        };
    }
}
