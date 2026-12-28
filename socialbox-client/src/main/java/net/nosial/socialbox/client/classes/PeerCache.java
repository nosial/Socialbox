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

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PeerCache
{
    private final int capacity;
    private final long ttl;
    private final Map<PeerAddress, Entry> entries;

    /**
     * A cached peer.
     *
     * @param state The verified account state.
     * @param resolved When it was verified.
     * @param keyChanged Whether its log did not extend the one cached before.
     * @param replaced Whether another account (another account id) holds the address than the one cached before.
     */
    public record Entry(AccountState state, long resolved, boolean keyChanged, boolean replaced)
    {
    }

    /**
     * Creates a cache.
     *
     * @param capacity The most peers kept.
     * @param ttl How long a verified state is reused before it is fetched again, in milliseconds.
     */
    public PeerCache(int capacity, long ttl)
    {
        this.capacity = Math.max(16, capacity);
        this.ttl = Math.max(0, ttl);
        this.entries = new LinkedHashMap<>(256, 0.75f, true)
        {
            @Override
            protected boolean removeEldestEntry(Map.Entry<PeerAddress, PeerCache.Entry> eldest)
            {
                return this.size() > PeerCache.this.capacity;
            }
        };
    }

    /**
     * Returns a peer's state if it was verified recently enough to reuse.
     *
     * @param address The peer.
     * @return The entry, or null.
     */
    public synchronized Entry fresh(PeerAddress address)
    {
        Entry entry = this.entries.get(address);
        return entry != null && System.currentTimeMillis() - entry.resolved() < this.ttl ? entry : null;
    }

    /**
     * Returns what the cache knows of a peer, however old.
     *
     * @param address The peer.
     * @return The entry, or null.
     */
    public synchronized Entry get(PeerAddress address)
    {
        return this.entries.get(address);
    }

    /**
     * Records a newly verified state.
     *
     * @param state The state.
     * @return The entry, flagging a log that does not extend the one cached before.
     */
    public synchronized Entry observe(AccountState state)
    {
        Entry previous = this.entries.get(state.getAddress());
        boolean replaced = previous != null && (previous.replaced() || (previous.state().getAccountId() != null && state.getAccountId() != null &&
                !Arrays.equals(previous.state().getAccountId(), state.getAccountId())));
        boolean changed = previous != null && !replaced && (previous.keyChanged() || !state.extendsHead(previous.state().getSeq(), previous.state().getHash()));
        Entry entry = new Entry(state, System.currentTimeMillis(), changed, replaced);
        this.entries.put(state.getAddress(), entry);
        return entry;
    }

    /**
     * Forgets a peer.
     *
     * @param address The peer.
     */
    public synchronized void forget(PeerAddress address)
    {
        this.entries.remove(address);
    }

    /**
     * Returns every cached peer, most recently seen first, for showing the people met recently.
     *
     * @return The entries.
     */
    public synchronized List<Entry> entries()
    {
        List<Entry> list = new ArrayList<>(this.entries.values());
        Collections.reverse(list);
        return list;
    }

    /**
     * Returns how many peers are cached.
     *
     * @return The count.
     */
    public synchronized int size()
    {
        return this.entries.size();
    }
}
