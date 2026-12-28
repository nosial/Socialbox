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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class StoreMap<V> extends StoreCollection<V>
{
    /**
     * Creates the view.
     *
     * @param name The collection's name.
     * @param type The value type.
     */
    StoreMap(String name, Class<V> type)
    {
        super(name, type, Data.CollectionType.MAP);
    }

    /**
     * Returns a value.
     *
     * @param owner The owner.
     * @param key The key.
     * @return The value, or null if absent or expired.
     */
    public V get(String owner, String key)
    {
        Map<String, Data.MapEntry> entries = this.data().maps.get(owner);
        Data.MapEntry entry = entries == null ? null : entries.get(key);
        if(entry == null || (entry.expires() != 0 && entry.expires() <= System.currentTimeMillis()))
        {
            return null;
        }

        return this.decode(entry.value());
    }

    /**
     * Sets a value.
     *
     * @param owner The owner.
     * @param key The key.
     * @param value The value.
     * @param expires When it expires (epoch milliseconds), 0 for never.
     */
    public void put(String owner, String key, V value, long expires)
    {
        Value stored = this.encode(value);
        this.store().mutate(this.data(), owner, data -> new Record(Record.Op.PUT, this.name, owner, key, 0, expires, stored));
    }

    /**
     * Sets a value only if the key is absent (or expired).
     *
     * @param owner The owner.
     * @param key The key.
     * @param value The value.
     * @param expires When it expires, 0 for never.
     * @return True if it was set.
     */
    public boolean putIfAbsent(String owner, String key, V value, long expires)
    {
        Value stored = this.encode(value);
        long now = System.currentTimeMillis();
        Record applied = this.store().mutate(this.data(), owner, data ->
        {
            Map<String, Data.MapEntry> entries = data.maps.get(owner);
            Data.MapEntry existing = entries == null ? null : entries.get(key);
            if(existing != null && (existing.expires() == 0 || existing.expires() > now))
            {
                return null;
            }

            return new Record(Record.Op.PUT, this.name, owner, key, 0, expires, stored);
        });

        if(applied == null)
        {
            this.store().release(stored);
        }

        return applied != null;
    }

    /**
     * Removes a value.
     *
     * @param owner The owner.
     * @param key The key.
     * @return True if it existed.
     */
    public boolean remove(String owner, String key)
    {
        return this.store().mutate(this.data(), owner, data ->
        {
            Map<String, Data.MapEntry> entries = data.maps.get(owner);
            return entries == null || !entries.containsKey(key) ? null : new Record(Record.Op.DELETE, this.name, owner, key, 0, 0, null);
        }) != null;
    }

    /**
     * Returns an owner's live values, in no particular order.
     *
     * @param owner The owner.
     * @return The values by key.
     */
    public Map<String, V> list(String owner)
    {
        Map<String, Data.MapEntry> entries = this.data().maps.get(owner);
        Map<String, V> values = new LinkedHashMap<>();
        if(entries == null)
        {
            return values;
        }

        long now = System.currentTimeMillis();
        for(Map.Entry<String, Data.MapEntry> entry : entries.entrySet())
        {
            if(entry.getValue().expires() == 0 || entry.getValue().expires() > now)
            {
                values.put(entry.getKey(), this.decode(entry.getValue().value()));
            }
        }

        return values;
    }

    /**
     * Returns how many live values an owner has.
     *
     * @param owner The owner.
     * @return The count.
     */
    public int count(String owner)
    {
        Map<String, Data.MapEntry> entries = this.data().maps.get(owner);
        if(entries == null)
        {
            return 0;
        }

        long now = System.currentTimeMillis();
        return (int) entries.values().stream().filter(entry -> entry.expires() == 0 || entry.expires() > now).count();
    }

    /**
     * Returns the owners with values.
     *
     * @return The owners.
     */
    public List<String> owners()
    {
        return new ArrayList<>(this.data().maps.keySet());
    }

    /**
     * Removes expired values.
     *
     * @param now The time.
     * @return How many were removed.
     */
    public int purgeExpired(long now)
    {
        int purged = 0;
        for(Map.Entry<String, Map<String, Data.MapEntry>> owner : this.data().maps.entrySet())
        {
            for(Map.Entry<String, Data.MapEntry> entry : owner.getValue().entrySet())
            {
                if(entry.getValue().expires() != 0 && entry.getValue().expires() <= now)
                {
                    String ownerName = owner.getKey();
                    String key = entry.getKey();
                    if(this.store().mutate(this.data(), ownerName, data ->
                    {
                        Map<String, Data.MapEntry> entries = data.maps.get(ownerName);
                        Data.MapEntry current = entries == null ? null : entries.get(key);
                        return current == null || current.expires() == 0 || current.expires() > now ? null :
                                new Record(Record.Op.DELETE, this.name, ownerName, key, 0, 0, null);
                    }) != null)
                    {
                        purged++;
                    }
                }
            }
        }

        return purged;
    }
}
