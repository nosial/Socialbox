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

import net.nosial.socialbox.objects.p2p.P2pEnvelope;
import net.nosial.socialbox.objects.p2p.P2pSignal;

/**
 * A call signal that opened and checked out. Its signature verified, its signer was a session of its
 * sender by the sender's account log, it named the scope and call it arrived in, it was current, and it was not seen
 * before.
 *
 * @param envelope The envelope it arrived in.
 * @param signal The signal.
 */
public record P2pReceived(P2pEnvelope envelope, P2pSignal signal)
{
}
