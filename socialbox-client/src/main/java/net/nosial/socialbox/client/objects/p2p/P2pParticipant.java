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

package net.nosial.socialbox.client.objects.p2p;

import net.nosial.socialbox.enums.p2p.P2pMediaType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.p2p.P2pCapacity;

import java.util.List;
import java.util.UUID;

/**
 * A device in a group call, as its own signed join says.
 *
 * @param account The account.
 * @param deviceKey The device's session key, which signs its signals and which directed signals name.
 * @param callKey The device's call key, which directed signals are sealed to.
 * @param route The device's session at the origin, which routes directed signals to it.
 * @param media The media it said it sends.
 * @param capacity What it sends and forwards.
 */
public record P2pParticipant(PeerAddress account, TypedKey deviceKey, TypedKey callKey, UUID route, List<P2pMediaType> media, P2pCapacity capacity)
{
}
