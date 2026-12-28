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

import net.nosial.socialbox.enums.p2p.P2pForwardType;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * A step of asking for a forwarded stream.
 *
 * @param type The step.
 * @param senderKey The device whose stream it is about.
 * @param forwarders With {@code full}, the devices that forward the stream now.
 */
public record P2pForward(P2pForwardType type, TypedKey senderKey, List<TypedKey> forwarders)
{
    public static final int MAX_FORWARDERS = 64;

    /**
     * Normalizes the list.
     */
    public P2pForward
    {
        forwarders = forwarders == null ? List.of() : List.copyOf(forwarders);
    }

    /**
     * Returns whether the step is known, names a stream, and lists at most {@value #MAX_FORWARDERS} forwarders.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.type != null && this.type != P2pForwardType.UNKNOWN && this.senderKey != null && this.forwarders.size() <= MAX_FORWARDERS;
    }
}
