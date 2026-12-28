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

import net.nosial.socialbox.objects.spaces.SealedRecord;

import java.util.List;

/**
 * A chat's live push (and long-poll) carries the messages of a public group chat, the sealed records of a private group
 * chat, or the envelopes of an account's direct chats, with the cursor they bring the reader to.
 *
 * @param chat The chat's address, or {@code direct} for an account's direct chat relay.
 * @param cursor The position after these changes.
 * @param messages A public chat's messages, service messages among them.
 * @param records A private chat's sealed records.
 * @param envelopes Direct chat envelopes.
 */
public record ChatLive(String chat, long cursor, List<ChatMessageView> messages, List<SealedRecord> records, List<ChatEnvelope> envelopes)
{
    /**
     * Normalizes the lists.
     */
    public ChatLive
    {
        messages = messages == null ? List.of() : List.copyOf(messages);
        records = records == null ? List.of() : List.copyOf(records);
        envelopes = envelopes == null ? List.of() : List.copyOf(envelopes);
    }
}
