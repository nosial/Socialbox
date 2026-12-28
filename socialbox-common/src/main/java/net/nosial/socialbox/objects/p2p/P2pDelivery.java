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

package net.nosial.socialbox.objects.p2p;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * A direct chat's envelope handed from the sender's server to the recipient's server with {@code p2pDeliverSignals}
 *
 * @param sender The sending account, of the delivering domain.
 * @param recipient The receiving account, of the receiving server.
 * @param chatUuid The direct chat.
 * @param envelope The envelope.
 */
public record P2pDelivery(PeerAddress sender, PeerAddress recipient, UUID chatUuid, P2pEnvelope envelope)
{
    public static final int MAX_PER_CALL = 256;
}
