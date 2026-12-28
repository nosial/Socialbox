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

package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.enums.contacts.GrantStatus;

import java.util.List;

/**
 * What a user lets a bot do, by the trust grant the user handed it.
 *
 * @param status Whether the grant holds, null if the bot has none.
 * @param scopes The scopes of a grant that holds, empty otherwise.
 * @param expires When the grant lapses (ms), 0 for never and without a grant.
 * @param missing The scopes the bot asks for that the user has not given.
 */
public record PeerAccess(GrantStatus status, List<String> scopes, long expires, List<String> missing)
{
    /**
     * Copies the lists.
     */
    public PeerAccess
    {
        scopes = List.copyOf(scopes);
        missing = List.copyOf(missing);
    }
}
