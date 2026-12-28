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

import net.nosial.socialbox.enums.p2p.P2pControlType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * A moderator's action on a group call's participant.
 *
 * @param type What it does.
 * @param target The participant's account.
 * @param targetKey One device of the participant, null for all of them.
 * @param volume The volume everyone hears the participant at, in percent, for {@code volume}.
 */
public record P2pControl(P2pControlType type, PeerAddress target, TypedKey targetKey, int volume)
{
    public static final int MAX_VOLUME = 200;

    /**
     * Returns whether the control names a known action, a target, and a volume within bounds.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.type != null && this.type != P2pControlType.UNKNOWN && this.target != null && !this.target.isHost() &&
                this.volume >= 0 && this.volume <= MAX_VOLUME;
    }
}
