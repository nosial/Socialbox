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

package net.nosial.socialbox.objects.updates;

import net.nosial.socialbox.objects.chats.ChatSignal;

import java.util.List;

/**
 * What changed in one update stream after a position. Every stream has its own item type: events of the
 * account journal, inbox items, sync records, direct chat envelopes, or a space's changes. Pushed pages carry the
 * position they continue from ({@code after}), so a client that missed one notices the gap and polls that stream.
 *
 * @param stream The stream.
 * @param after The position this page continues from.
 * @param items The changes, oldest first.
 * @param cursor The position after the last item, to poll from next.
 * @param more Whether more changes wait beyond this page.
 * @param reset Whether the position given is no longer covered: the client reloads the stream from scratch and
 *              continues from {@code cursor}.
 * @param floor For the direct chat relay, the last position the server forgot (events below it went to devices only).
 * @param signal A transient signal (typing) that changes no position, null otherwise.
 */
public record UpdatePage(String stream, long after, List<Object> items, long cursor, boolean more, boolean reset, Long floor, ChatSignal signal)
{
    /**
     * Normalizes the items.
     */
    public UpdatePage
    {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * Returns whether the page changes nothing.
     *
     * @return True if empty.
     */
    public boolean isEmpty()
    {
        return this.items.isEmpty() && !this.reset && this.signal == null;
    }
}
