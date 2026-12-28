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

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.p2p.P2pCallSettings;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A scope's group call as this device checked it. Every join, setting and control in it was signed by a
 * session of its account and allowed by the scope's governance, whatever the origin said.
 *
 * @param scope The scope.
 * @param callUuid The call.
 * @param started When the origin saw it start (ms).
 * @param settings The current settings.
 * @param participants The devices in it.
 * @param muted The accounts a moderator muted.
 * @param volumes The volume a moderator set per account, in percent.
 * @param removed The accounts a moderator removed, whose devices nobody connects to.
 */
public record P2pCallView(String scope, UUID callUuid, long started, P2pCallSettings settings, List<P2pParticipant> participants,
                          Set<PeerAddress> muted, Map<PeerAddress, Integer> volumes, Set<PeerAddress> removed)
{
}
