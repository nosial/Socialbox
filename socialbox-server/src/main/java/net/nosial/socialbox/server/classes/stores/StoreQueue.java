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

package net.nosial.socialbox.server.classes.stores;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * A retry queue of the temporary store, holding items by owner and key, each due at a time. Workers claim due items,
 * which leases them (moves them a lease into the future) so a crashed worker's items come back by themselves, and
 * then remove, update or reschedule them.
 *
 * @param <V> The value type.
 */
public final class StoreQueue<V> extends StoreCollection<V>
{
    /**
     * A queued item.
     *
     * @param owner The owner.
     * @param key The key.
     * @param value The value.
     * @param notBefore When it is due.
     * @param <V> The value type.
     */
    public record Item<V>(String owner, String key, V value, long notBefore)
    {
    }

    /**
     * Creates the view.
     *
     * @param name The collection's name.
     * @param type The value type.
     */
    StoreQueue(String name, Class<V> type)
    {
        super(name, type, Data.CollectionType.QUEUE);
    }

    /**
     * Adds or replaces an item.
     *
     * @param owner The owner.
     * @param key The key.
     * @param value The value.
     * @param notBefore When it is due.
     */
    public void put(String owner, String key, V value, long notBefore)
    {
        Value stored = this.encode(value);
        this.store().mutate(this.data(), owner, data -> new Record(Record.Op.ENQUEUE, this.name, owner, key, 0, notBefore, stored));
    }

    /**
     * Returns an item.
     *
     * @param owner The owner.
     * @param key The key.
     * @return The item, or null.
     */
    public Item<V> get(String owner, String key)
    {
        Map<String, Data.QueueItem> items = this.data().queues.get(owner);
        Data.QueueItem item = items == null ? null : items.get(key);
        return item == null ? null : new Item<>(owner, key, this.decode(item.value()), item.notBefore());
    }

    /**
     * Claims due items, leasing each.
     *
     * @param now The time.
     * @param lease How long the claim holds, in milliseconds.
     * @param limit The most to claim.
     * @param filter Which items to claim by owner and key, may be null for all; tested before an item is decoded.
     * @return The claimed items.
     */
    public List<Item<V>> claim(long now, long lease, int limit, BiPredicate<String, String> filter)
    {
        Data data = this.data();
        List<Item<V>> claimed = new ArrayList<>();
        List<Data.QueueItem> candidates = new ArrayList<>();
        synchronized(data.due)
        {
            for(Data.QueueItem item : data.due)
            {
                // Wide enough that items skipped by the filter (an attempt of theirs is running) cannot starve the rest
                if(item.notBefore() > now || candidates.size() >= limit * 8L + 256)
                {
                    break;
                }

                candidates.add(item);
            }
        }

        for(Data.QueueItem candidate : candidates)
        {
            if(claimed.size() >= limit)
            {
                break;
            }

            if(filter != null && !filter.test(candidate.owner(), candidate.key()))
            {
                continue;
            }

            Item<V> item = new Item<>(candidate.owner(), candidate.key(), this.decode(candidate.value()), candidate.notBefore());

            Record leased = this.store().mutate(data, candidate.owner(), current ->
            {
                Map<String, Data.QueueItem> items = current.queues.get(candidate.owner());
                Data.QueueItem live = items == null ? null : items.get(candidate.key());
                return live == null || live.notBefore() > now ? null :
                        new Record(Record.Op.RESCHEDULE, this.name, candidate.owner(), candidate.key(), 0, now + lease, null);
            });

            if(leased != null)
            {
                claimed.add(item);
            }
        }

        return claimed;
    }

    /**
     * Removes an item.
     *
     * @param owner The owner.
     * @param key The key.
     * @return True if it existed.
     */
    public boolean remove(String owner, String key)
    {
        return this.store().mutate(this.data(), owner, data ->
        {
            Map<String, Data.QueueItem> items = data.queues.get(owner);
            return items == null || !items.containsKey(key) ? null : new Record(Record.Op.DEQUEUE, this.name, owner, key, 0, 0, null);
        }) != null;
    }

    /**
     * Removes every owner's items whose key passes a filter.
     *
     * @param filter Which keys to remove.
     */
    public void removeKeys(Predicate<String> filter)
    {
        this.data().queues.forEach((owner, items) -> items.keySet().stream().filter(filter).toList().forEach(key -> this.remove(owner, key)));
    }

    /**
     * Returns an owner's items.
     *
     * @param owner The owner.
     * @return The items.
     */
    public List<Item<V>> list(String owner)
    {
        Map<String, Data.QueueItem> items = this.data().queues.get(owner);
        List<Item<V>> list = new ArrayList<>();
        if(items != null)
        {
            for(Data.QueueItem item : items.values())
            {
                list.add(new Item<>(owner, item.key(), this.decode(item.value()), item.notBefore()));
            }
        }

        return list;
    }

    /**
     * Returns how many items an owner has.
     *
     * @param owner The owner.
     * @return The count.
     */
    public int count(String owner)
    {
        Map<String, Data.QueueItem> items = this.data().queues.get(owner);
        return items == null ? 0 : items.size();
    }

    /**
     * Returns the owners with items.
     *
     * @return The owners.
     */
    public List<String> owners()
    {
        return new ArrayList<>(this.data().queues.keySet());
    }
}
