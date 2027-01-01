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

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public final class Outbox
{
    private static final String OUTBOX = "outbox";

    private final SocialboxClient client;
    private final Object lock = new Object();

    /**
     * A call waiting for its server's answer.
     *
     * @param id Local id of the entry.
     * @param domain The server the call goes to.
     * @param method The method.
     * @param parameters Its parameters, with their final identifiers, as MessagePack (which keeps bytes as bytes).
     * @param created When it was first sent (ms).
     */
    public record Entry(UUID id, String domain, StandardMethod method, byte[] parameters, long created)
    {
    }

    /**
     * Creates the outbox of a client.
     *
     * @param client The client whose local history keeps it.
     */
    public Outbox(SocialboxClient client)
    {
        this.client = client;
    }

    /**
     * Calls an idempotent method on a target (the client or one of its {@code forDomain} clients), keeping it until the
     * server answers. Without an unlocked history it is a plain call with retries.
     *
     * @param target The client the call goes through.
     * @param method The method.
     * @param parameters The parameters.
     * @param type The result type.
     * @param <T> The result type.
     * @return The result.
     */
    public <T> T call(SocialboxClient target, StandardMethod method, Map<String, Object> parameters, Class<T> type)
    {
        Entry entry = new Entry(Uuids.generate(), target.getDomain(), method, Codec.encode(Encoding.MSGPACK, parameters), System.currentTimeMillis());
        boolean kept = this.update(entries -> entries.add(entry));
        try
        {
            T result = Retries.idempotent(() -> target.call(method, parameters, type));
            this.forget(kept, entry);
            return result;
        }
        catch(SocialboxException e)
        {
            // Only a call whose outcome is unknown stays; every answer (refusals included) ends it
            if(!(e instanceof TransportException))
            {
                this.forget(kept, entry);
            }

            throw e;
        }
    }

    /**
     * Returns the calls still waiting for an answer, oldest first, for showing them as sending.
     *
     * @return The entries.
     */
    public List<Entry> entries()
    {
        LocalHistory history = this.client.getHistory();
        if(history == null || !history.isUnlocked())
        {
            return List.of();
        }

        synchronized(this.lock)
        {
            try
            {
                Entry[] entries = history.loadState(OUTBOX, Entry[].class);
                return entries == null ? List.of() : List.of(entries);
            }
            catch(IOException e)
            {
                return List.of();
            }
        }
    }

    /**
     * Sends the waiting calls again, oldest first. It stops at the first one whose server is still out of reach, so
     * the rest keep their order.
     *
     * @return How many were answered.
     */
    public int resend()
    {
        int answered = 0;
        Set<String> unreachable = new HashSet<>();
        for(Entry entry : this.entries())
        {
            if(unreachable.contains(entry.domain()))
            {
                continue;
            }

            try
            {
                @SuppressWarnings("unchecked")
                Map<String, Object> parameters = Codec.decode(Encoding.MSGPACK, entry.parameters(), Map.class);
                this.client.forDomain(entry.domain()).call(entry.method(), parameters, Object.class);
            }
            catch(TransportException e)
            {
                unreachable.add(entry.domain());
                continue;
            }
            catch(SocialboxException e)
            {
                // Answered with a refusal, which ends it too
            }

            this.forget(true, entry);
            answered++;
        }

        return answered;
    }

    /**
     * Removes the entry from the persisted outbox when it was previously kept.
     *
     * @param kept Whether the entry was kept in the outbox.
     * @param entry The entry to remove, matched by its local id.
     */
    private void forget(boolean kept, Entry entry)
    {
        if(kept)
        {
            this.update(entries -> entries.removeIf(candidate -> candidate.id().equals(entry.id())));
        }
    }

    /**
     * Updates the persisted outbox entries using the supplied change when local history is available and unlocked.
     *
     * @param change The change to apply to the loaded entries before saving them again.
     * @return True when the entries were updated and saved, false when history is unavailable, locked, or cannot be read or written.
     */
    private boolean update(Consumer<List<Entry>> change)
    {
        LocalHistory history = this.client.getHistory();
        if(history == null || !history.isUnlocked())
        {
            return false;
        }

        synchronized(this.lock)
        {
            try
            {
                Entry[] stored = history.loadState(OUTBOX, Entry[].class);
                List<Entry> entries = new ArrayList<>(stored == null ? List.of() : Arrays.asList(stored));
                change.accept(entries);
                history.saveState(OUTBOX, entries.toArray(Entry[]::new));
                return true;
            }
            catch(IOException e)
            {
                return false;
            }
        }
    }
}
