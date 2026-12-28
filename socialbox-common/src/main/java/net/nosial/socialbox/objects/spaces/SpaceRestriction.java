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

package net.nosial.socialbox.objects.spaces;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * A ban or a mute in a space, as its log placed it, who placed it, when, and until when. A restriction with an end
 * stops holding at that time; every replica decides it from the log entries' signed times and its own clock, so the
 * origin and every member agree.
 *
 * @param by The owner or administrator that placed it.
 * @param since When it was placed (the entry's time, ms).
 * @param until When it ends (ms), 0 for never.
 */
public record SpaceRestriction(PeerAddress by, long since, long until)
{
    /**
     * Returns whether the restriction holds at a time, from when it was placed until it ends. What the account wrote
     * before it was placed stays; members check that a private space's signed times fit the origin's order, so nobody
     * backdates past a restriction.
     *
     * @param now The time (ms).
     * @return True if it holds.
     */
    public boolean holdsAt(long now)
    {
        return now >= this.since && (this.until <= 0 || now < this.until);
    }

    /**
     * Returns the restrictions of a map that hold at a time.
     *
     * @param restrictions The restrictions by account.
     * @param now The time (ms).
     * @return The ones that hold.
     */
    public static <K> Map<K, SpaceRestriction> holding(Map<K, SpaceRestriction> restrictions, long now)
    {
        Map<K, SpaceRestriction> holding = new HashMap<>();
        restrictions.forEach((key, restriction) ->
        {
            if(restriction.holdsAt(now))
            {
                holding.put(key, restriction);
            }
        });
        return Collections.unmodifiableMap(holding);
    }
}
