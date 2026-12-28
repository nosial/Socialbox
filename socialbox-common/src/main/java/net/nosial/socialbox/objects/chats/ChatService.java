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

/**
 * What a service message of a group chat comes from. It is the signed log entry, or the signed batch of joins and leaves,
 * that the origin gave a place among the messages. The origin adds nothing of its own, so readers check the signatures
 * and read what happened from them ({@link ChatServiceMessage}).
 *
 * @param entry The log entry, null for a roster batch.
 * @param roster The roster batch, null for a log entry.
 */
public record ChatService(ChatEntry entry, ChatRosterBatch roster)
{
    /**
     * Returns whether this names exactly one source.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return (this.entry == null) != (this.roster == null);
    }
}
