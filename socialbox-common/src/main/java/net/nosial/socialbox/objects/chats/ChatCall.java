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

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.enums.p2p.P2pCallOutcome;
import net.nosial.socialbox.enums.p2p.P2pMediaType;

import java.util.List;
import java.util.UUID;

/**
 * A direct call, recorded in its chat as a {@code call} message once it ended, so call history and missed calls reach
 * every device of both accounts like any message.
 *
 * @param callUuid The call.
 * @param media The media it offered.
 * @param outcome How it ended.
 * @param duration How long it was connected (ms), 0 when it never was.
 */
public record ChatCall(UUID callUuid, List<P2pMediaType> media, P2pCallOutcome outcome, long duration)
{
    public static final int MAX_MEDIA = 8;

    /**
     * Normalizes the list.
     */
    public ChatCall
    {
        media = media == null ? List.of() : List.copyOf(media);
    }

    /**
     * Returns whether the record names a call, a known outcome and a duration that is not negative.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return Uuids.isValid(this.callUuid) && this.media.size() <= MAX_MEDIA && this.outcome != null &&
                this.outcome != P2pCallOutcome.UNKNOWN && this.duration >= 0;
    }
}
