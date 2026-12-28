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

package net.nosial.socialbox.client.objects.inbox;

import java.util.UUID;
import java.util.List;

/**
 * The state of one message, a record of the sealed {@code inbox.state} collection named by the hexadecimal
 * delivery id. A message without one is unread, in the folder the account's routing gives
 * its type and sender ({@link InboxPreferences}, {@link ContactRule}). The server never sees folders, flags or labels.
 *
 * @param folderUuid The folder, a role name ({@code inbox}, {@code notifications}, {@code sent}, {@code trash}, ...) or a
 *                 custom folder's id; null while the message stays where routing files it.
 * @param flags The flags, any of {@code seen}, {@code flagged}, {@code answered} and {@code forwarded}.
 * @param labels The ids of the labels attached.
 */
public record MailboxState(UUID folderUuid, List<String> flags, List<String> labels)
{
    public static final MailboxState DEFAULT = new MailboxState(null, List.of(), List.of());

    /**
     * Normalizes the lists.
     */
    public MailboxState
    {
        flags = flags == null ? List.of() : List.copyOf(flags);
        labels = labels == null ? List.of() : List.copyOf(labels);
    }

    /**
     * Returns whether a flag is set.
     *
     * @param flag The flag.
     * @return True if set.
     */
    public boolean hasFlag(String flag)
    {
        return this.flags.contains(flag);
    }
}
