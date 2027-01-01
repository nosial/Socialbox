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

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.stores.StoreStream;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.objects.AccountRow;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class EventJournal
{
    private static final StoreStream<StoredEvent> EVENTS = TransientStore.stream("events", StoredEvent.class);

    /**
     * An event as stored; its id is its position in the stream.
     *
     * @param type The type.
     * @param data The plain data.
     * @param created When it was published.
     */
    public record StoredEvent(EventType type, Object data, long created)
    {
    }

    /**
     * Publishes an event to a local account.
     *
     * @param address The account; events for other domains' accounts and the host are dropped.
     * @param type The event type.
     * @param data The event data.
     */
    public static void publish(PeerAddress address, EventType type, Object data)
    {
        if(address == null || !ServerIdentity.isLocal(address) || address.isHost())
        {
            return;
        }

        AccountRow peer = AccountManager.getAccountByUsername(address.username());
        if(peer != null)
        {
            publish(peer.uuid(), type, data);
        }
    }

    /**
     * Publishes an event to an account.
     *
     * @param accountUuid The account.
     * @param type The event type.
     * @param data The event data.
     */
    public static void publish(UUID accountUuid, EventType type, Object data)
    {
        EVENTS.append(accountUuid.toString(), new StoredEvent(type, Codec.toPlain(data), System.currentTimeMillis()));
        if(type == EventType.PROFILE_CHANGED)
        {
            UpdateHub.changed(UpdateHub.topic(UpdateStreams.ACCOUNT, accountUuid));
            return;
        }

        UpdateHub.changed(accountUuid, UpdateStreams.ACCOUNT);
    }

    /**
     * Reads the account stream after a cursor.
     *
     * @param accountUuid The account.
     * @param after The cursor.
     * @param limit The most events to return.
     * @param types The event types to return, empty for all.
     * @return The page; {@code reset} when the cursor is ahead of the journal or behind what it still holds.
     */
    public static UpdatePage page(UUID accountUuid, long after, int limit, Set<String> types)
    {
        String owner = accountUuid.toString();
        long latest = EVENTS.last(owner);
        if(after > latest || after < EVENTS.floor(owner))
        {
            return new UpdatePage(UpdateStreams.ACCOUNT, after, List.of(), latest, false, true, null, null);
        }

        if(after == latest)
        {
            return new UpdatePage(UpdateStreams.ACCOUNT, after, List.of(), after, false, false, null, null);
        }

        List<StoreStream.Entry<StoredEvent>> entries = EVENTS.after(owner, after, limit + 1,
                event -> types.isEmpty() || types.contains(event.type().getName()));
        boolean more = entries.size() > limit;
        List<Object> items = new ArrayList<>(Math.min(entries.size(), limit));
        for(int i = 0; i < entries.size() && i < limit; i++)
        {
            StoreStream.Entry<StoredEvent> entry = entries.get(i);
            items.add(new Event(entry.seq(), entry.value().type(), entry.value().data(), entry.value().created()));
        }

        long cursor = more ? entries.get(limit - 1).seq() : entries.isEmpty() ? latest : Math.max(latest, entries.getLast().seq());
        return new UpdatePage(UpdateStreams.ACCOUNT, after, items, cursor, more, false, null, null);
    }

    /**
     * Returns the position of an account's newest event.
     *
     * @param accountUuid The account.
     * @return The position, 0 if none.
     */
    public static long latestSeq(UUID accountUuid)
    {
        return EVENTS.last(accountUuid.toString());
    }

    /**
     * Drops every event of an account being erased.
     *
     * @param accountUuid The account.
     */
    public static void erase(UUID accountUuid)
    {
        String owner = accountUuid.toString();
        EVENTS.trim(owner, EVENTS.last(owner));
    }

    /**
     * Drops events older than the retention, keeping every account's newest.
     *
     * @return How many accounts' journals were trimmed.
     */
    public static int prune()
    {
        long cutoff = System.currentTimeMillis() - Configuration.getUpdatesConfiguration().retention();
        int trimmed = 0;
        for(String owner : EVENTS.owners())
        {
            long latest = EVENTS.last(owner);
            long floor = EVENTS.floor(owner);
            for(StoreStream.Entry<StoredEvent> entry : (Iterable<StoreStream.Entry<StoredEvent>>) EVENTS.scan(owner, floor, 1024, null)::iterator)
            {
                if(entry.seq() >= latest || entry.value().created() >= cutoff)
                {
                    break;
                }

                floor = entry.seq();
            }

            if(floor > EVENTS.floor(owner))
            {
                EVENTS.trim(owner, floor);
                trimmed++;
            }
        }

        return trimmed;
    }
}
