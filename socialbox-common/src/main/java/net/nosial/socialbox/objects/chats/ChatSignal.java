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

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * An ephemeral signal of a chat (someone is typing), pushed and never stored. In a public chat it names its sender;
 * in a private chat and a direct chat it is sealed, so only members read who it is.
 *
 * @param chat The chat's address, or {@code direct:<hex chat id>}.
 * @param from The sender, in a public chat; null otherwise.
 * @param type What it signals, {@code typing} from a member or {@code call} from the scope's origin when its call changed,
 *             or {@code ended} from a private space's origin when a rekey ended the subscription.
 * @param sealed The sealed signal of a private or direct chat, null otherwise.
 */
public record ChatSignal(String chat, PeerAddress from, String type, byte[] sealed)
{
    public static final String TYPING = "typing";
    public static final String CALL = "call";
    public static final String ENDED = "ended";
}
