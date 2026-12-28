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

package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.updates.UpdateBatch;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdateSelection;

import java.util.List;

public final class UpdatesMethods extends AbstractMethods
{
    /**
     * Creates the update methods.
     *
     * @param client The client.
     */
    public UpdatesMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Reads streams after positions, answering at once.
     *
     * @param streams The streams and positions; a null position asks only for the current one. Null for the
     *                session's selected streams.
     * @param types The account event types wanted, null for the session's selection.
     * @param limit The most items per stream, null for the server's page size.
     * @return The pages, in the order asked.
     */
    public UpdateBatch poll(List<UpdateCursor> streams, List<String> types, Integer limit)
    {
        return this.call(StandardMethod.UPDATES_POLL, parameters("streams", streams, "types", types, "limit", limit), UpdateBatch.class);
    }

    /**
     * Chooses what the session follows by default and is pushed. Empty lists restore the defaults.
     *
     * @param streams The streams, empty for the account's own.
     * @param types The account event types, empty for all.
     * @return The stored selection.
     */
    public UpdateSelection set(List<String> streams, List<String> types)
    {
        return this.call(StandardMethod.UPDATES_SET, parameters("streams", streams, "types", types), UpdateSelection.class);
    }

    /**
     * Sets the push endpoint (a Web Push or UnifiedPush URL) that wakes this session while it does not listen. A wake
     * carries nothing; the device then polls its streams.
     *
     * @param endpoint The https endpoint, null to stop wake-ups.
     */
    public void setPush(String endpoint)
    {
        this.call(StandardMethod.SESSIONS_SET_PUSH, parameters("endpoint", endpoint), Boolean.class);
    }

    /**
     * Has streams pushed to this client's update listener, on any transport. HTTP receives the pushes by waiting
     * ({@link SocialboxClient#awaitPushes}), which {@link net.nosial.socialbox.client.classes.UpdateStream} does.
     *
     * @param streams The streams; a position replays what came after it. Null for the session's selected streams.
     * @param types The account event types wanted, null for the session's selection.
     * @return The position each stream is followed from.
     */
    public UpdateBatch subscribe(List<UpdateCursor> streams, List<String> types)
    {
        return this.call(StandardMethod.UPDATES_SUBSCRIBE, parameters("listener", this.client.getUpdateListener(), "streams", streams, "types", types), UpdateBatch.class);
    }

    /**
     * Stops pushing streams to the session.
     *
     * @param streams The streams, null for all (the session then stays unsubscribed until it subscribes again).
     * @return True if something was followed.
     */
    public boolean unsubscribe(List<String> streams)
    {
        return this.callBoolean(StandardMethod.UPDATES_UNSUBSCRIBE, parameters("streams", streams));
    }
}
