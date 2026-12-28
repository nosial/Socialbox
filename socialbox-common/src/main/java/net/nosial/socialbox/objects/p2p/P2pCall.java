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

import java.util.List;
import java.util.UUID;

/**
 * A scope's current group call. A public scope's envelopes carry their signals in the clear, checked
 * by the origin and again by every reader. A private scope's envelopes are sealed, and members open and check them.
 *
 * @param scope The scope.
 * @param callUuid The call.
 * @param started When the origin saw it start (ms).
 * @param settings The envelopes holding the call's settings, newest first. In a public scope that is the one current
 *                 envelope. In a private scope it is each session's latest settings signal, followed by the join that
 *                 started the call, since the origin cannot tell which of them the space's rules allow.
 * @param participants Each device's latest join.
 * @param controls The call's controls, oldest first.
 */
public record P2pCall(String scope, UUID callUuid, long started, List<P2pEnvelope> settings, List<P2pEnvelope> participants, List<P2pEnvelope> controls)
{
    /**
     * Normalizes the lists.
     */
    public P2pCall
    {
        settings = settings == null ? List.of() : List.copyOf(settings);
        participants = participants == null ? List.of() : List.copyOf(participants);
        controls = controls == null ? List.of() : List.copyOf(controls);
    }
}
