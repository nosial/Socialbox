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

import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.interfaces.SpaceRecordInterface;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.files.FileReference;

import java.util.List;

/**
 * What one sealed record of a private group chat holds: one signed log entry, or one signed message with its content.
 *
 * @param entry A log entry, may be null.
 * @param message A message, may be null.
 * @param content The message's content, may be null.
 * @param standing The author's standing, beside every log entry and now and then beside what it writes, may be null.
 * @param pass The author's scoped pass for the space's thread, beside its standing, so members reach it while it is hidden. May be null.
 * @param keys A secret for the account the entry gives a role or the space to, which only that account opens. May be null.
 */
public record ChatRecord(ChatEntry entry, ChatMessage message, ChatContent content, Standing standing, ReachPass pass, SealedKey keys) implements SpaceRecordInterface
{
    /**
     * Creates a record without a standing.
     *
     * @param entry A log entry, may be null.
     * @param message A message, may be null.
     * @param content The message's content, may be null.
     */
    public ChatRecord(ChatEntry entry, ChatMessage message, ChatContent content)
    {
        this(entry, message, content, null, null, null);
    }

    /**
     * Creates a record without a pass.
     *
     * @param entry A log entry, may be null.
     * @param message A message, may be null.
     * @param content The message's content, may be null.
     * @param standing The author's standing, may be null.
     */
    public ChatRecord(ChatEntry entry, ChatMessage message, ChatContent content, Standing standing)
    {
        this(entry, message, content, standing, null, null);
    }

    @Override
    public List<FileReference> files()
    {
        return this.content == null ? List.of() : this.content.files();
    }
}
