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

package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public interface UpdateStreamProviderInterface
{
    /**
     * Returns whether this provider serves a stream.
     *
     * @param stream The stream's name.
     * @return True if served here.
     */
    boolean accepts(String stream);

    /**
     * Returns whether this provider's streams live in memory only and lose their worth within seconds (calls). They
     * are pushed before all others, without waiting for the disk.
     *
     * @return True if transient, false by default.
     */
    default boolean isTransient()
    {
        return false;
    }

    /**
     * Checks that a session may follow a stream and returns the topic that wakes it. Called per poll and
     * subscription, and reads afterwards are not checked again. What ends the access ends the subscription
     * ({@code UpdateHub.end}).
     *
     * @param session The session.
     * @param cursor The cursor, with the proof of a private space.
     * @param method The method that asks, which a space proof is bound to.
     * @return The topic.
     */
    String open(SessionRow session, UpdateCursor cursor, String method);

    /**
     * Returns the stream's current position.
     *
     * @param session The session.
     * @param stream The stream.
     * @return The position.
     */
    long head(SessionRow session, String stream);

    /**
     * Returns the current positions of several streams at once, for a connection that follows many from now (an
     * account's joined chats on every new connection). Providers that can read them in one query override it.
     *
     * @param session The session.
     * @param streams The streams.
     * @return The positions by stream.
     */
    default Map<String, Long> heads(SessionRow session, List<String> streams)
    {
        Map<String, Long> heads = new HashMap<>();
        for(String stream : streams)
        {
            heads.put(stream, this.head(session, stream));
        }

        return heads;
    }

    /**
     * Reads what changed after a position.
     *
     * @param session The session.
     * @param stream The stream.
     * @param after The position.
     * @param limit The most items.
     * @param types The event types wanted (account stream only), empty for all.
     * @return The page.
     */
    UpdatePage read(SessionRow session, String stream, long after, int limit, Set<String> types);

    /**
     * Reads many streams of this provider after their positions. Providers whose streams live in shared tables read
     * them together, so one call costs a few statements however many streams it names.
     *
     * @param session The session.
     * @param after Each stream's position, in the order to answer.
     * @param limit The most items per stream.
     * @param types The event types wanted (account stream only), empty for all.
     * @return One page per stream, in the order given.
     */
    default List<UpdatePage> reads(SessionRow session, Map<String, Long> after, int limit, Set<String> types)
    {
        List<UpdatePage> pages = new ArrayList<>(after.size());
        after.forEach((stream, position) -> pages.add(this.read(session, stream, position, limit, types)));
        return pages;
    }

    /**
     * Returns the streams of this provider that a session's account follows by membership (for example the public
     * group chats it is on the roster of); a streaming connection is subscribed to them automatically.
     *
     * @param session The session.
     * @param limit The most streams.
     * @return The stream names, none by default.
     */
    default List<String> joined(SessionRow session, int limit)
    {
        return List.of();
    }
}
