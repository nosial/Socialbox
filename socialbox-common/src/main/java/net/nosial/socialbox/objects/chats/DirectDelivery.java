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
 * One direct chat envelope handed from the sender's server to the recipient's server with chatsDeliver. The
 * recipient's server stores it only if the recipient registered the chat with this sender.
 *
 * @param recipient The recipient, an account of the receiving server.
 * @param sender The sender, an account of the delivering server.
 * @param envelope The sealed envelope.
 */
public record DirectDelivery(PeerAddress recipient, PeerAddress sender, ChatEnvelope envelope)
{
}
