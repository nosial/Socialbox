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

import net.nosial.socialbox.annotations.ClientSide;
import net.nosial.socialbox.enums.AuthorStatus;

import java.util.Map;

/**
 * A public group chat's message as its origin serves it, or a service message. A message comes with its content, the newest edit, and
 * what the origin folds in (deletion, moderation, pins and reaction counts), so clients read history without
 * replaying every edit and reaction themselves. Everything signed can be checked; the counts are the origin's word.
 *
 * @param message The signed message, null for a service message.
 * @param content Its content (the newest edit's), null once deleted or removed (moderators still see removed content).
 * @param edit The newest signed edit, null if never edited.
 * @param seq Its position in the chat.
 * @param deleted Whether its author deleted it.
 * @param removed Whether a moderator removed it.
 * @param pinned Whether it is pinned.
 * @param reactions The reaction counts by emoji.
 * @param modseq The chat position of its last change (edit, deletion, reaction).
 * @param withheld Whether the server withheld it (management function set), which removed its content.
 * @param service What a service message comes from, null for every other message.
 * @param author What the client that read it found out about its author, null until it was checked.
 */
public record ChatMessageView(ChatMessage message, ChatContent content, ChatMessage edit, long seq, boolean deleted, boolean removed, boolean pinned, Map<String, Long> reactions, long modseq, boolean withheld,
                              ChatService service, @ClientSide AuthorStatus author)
{
    public ChatMessageView
    {
        reactions = reactions == null ? Map.of() : Map.copyOf(reactions);
    }

    /**
     * Creates the view of a message.
     *
     * @param message The signed message.
     * @param content Its content.
     * @param edit The newest signed edit.
     * @param seq Its position in the chat.
     * @param deleted Whether its author deleted it.
     * @param removed Whether a moderator removed it.
     * @param pinned Whether it is pinned.
     * @param reactions The reaction counts by emoji.
     * @param modseq The chat position of its last change.
     * @param withheld Whether the server withheld it.
     */
    public ChatMessageView(ChatMessage message, ChatContent content, ChatMessage edit, long seq, boolean deleted, boolean removed, boolean pinned,
                           Map<String, Long> reactions, long modseq, boolean withheld)
    {
        this(message, content, edit, seq, deleted, removed, pinned, reactions, modseq, withheld, null, null);
    }

    /**
     * Creates the view of a service message.
     *
     * @param service What it comes from.
     * @param seq Its position in the chat.
     * @param modseq Its change position.
     * @return The view.
     */
    public static ChatMessageView of(ChatService service, long seq, long modseq)
    {
        return new ChatMessageView(null, null, null, seq, false, false, false, null, modseq, false, service, null);
    }

    /**
     * Returns the message labelled with what is known of its author. Without proof of the author only its plain text stays.
     *
     * @param status The status.
     * @return The labelled message.
     */
    public ChatMessageView withAuthor(AuthorStatus status)
    {
        return new ChatMessageView(this.message, status.isProven() || this.content == null ? this.content : this.content.inert(), this.edit, this.seq, this.deleted,
                this.removed, this.pinned, this.reactions, this.modseq, this.withheld, this.service, status);
    }

    /**
     * Returns whether this is a service message, which has no {@link #message()}.
     *
     * @return True for a service message.
     */
    public boolean isService()
    {
        return this.service != null;
    }
}
