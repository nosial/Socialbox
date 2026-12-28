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

import java.util.List;

/**
 * The updates a session wants, which streams are pushed to it and polled by default, and which event
 * types of the account journal it hears. Bots use it to receive only what they act on.
 *
 * @param streams The streams; empty for the session's own streams.
 * @param types The event types of the {@code account} stream; empty for all of them.
 */
public record UpdateSelection(List<String> streams, List<String> types)
{
    /**
     * Normalizes the lists.
     */
    public UpdateSelection
    {
        streams = streams == null ? List.of() : List.copyOf(streams);
        types = types == null ? List.of() : List.copyOf(types);
    }
}
