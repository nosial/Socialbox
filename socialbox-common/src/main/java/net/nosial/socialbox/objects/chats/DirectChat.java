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

import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * A direct chat as the account's devices keep it, one record of the sealed {@code chats.direct} collection: who it is
 * with and its keys, so every device opens it.
 *
 * @param chatUuid The chat (16 bytes).
 * @param peer The other account.
 * @param keys The chat's keys by epoch, the newest last.
 * @param state {@code pending} (invited, not answered), {@code active}, {@code declined} or {@code closed}.
 * @param initiator Whether this account started it.
 * @param created When it was started (ms).
 * @param alias The identity of another network the peer speaks for in this chat (a bridged conversation), null if none.
 * @param floor The lowest epoch whose keys are kept. Those below it were deleted, and no device's older copy brings them back.
 */
public record DirectChat(UUID chatUuid, PeerAddress peer, List<DirectKey> keys, String state, boolean initiator, long created, Alias alias, long floor)
{
    public static final String PENDING = "pending";
    public static final String ACTIVE = "active";
    public static final String DECLINED = "declined";
    public static final String CLOSED = "closed";
    public static final int MAX_EPOCH_KEYS = 8;
    public static final long REKEY_AFTER_MILLIS = 24L * 60 * 60 * 1000;
    public static final int REKEY_AFTER_EVENTS = 100;
    public static final long KEEP_REPLACED_MILLIS = 30L * 24 * 60 * 60 * 1000;

    /**
     * Makes a chat without a floor, which keeps every key.
     *
     * @param chatUuid The chat.
     * @param peer The other account.
     * @param keys The chat's keys.
     * @param state Its state.
     * @param initiator Whether this account started it.
     * @param created When it was started (ms).
     * @param alias The identity of another network the peer speaks for in this chat, null if none.
     */
    public DirectChat(UUID chatUuid, PeerAddress peer, List<DirectKey> keys, String state, boolean initiator, long created, Alias alias)
    {
        this(chatUuid, peer, keys, state, initiator, created, alias, 0);
    }

    /**
     * Normalizes the keys, ordered by epoch and then by key bytes (unsigned), without repeats and without those below the floor.
     */
    public DirectChat
    {
        List<DirectKey> sorted = new ArrayList<>(keys == null ? List.of() : keys);
        sorted.sort(Comparator.comparingLong(DirectKey::epoch).thenComparing(DirectKey::key, Arrays::compareUnsigned));
        sorted.removeIf(key -> key.epoch() < floor);
        List<DirectKey> unique = new ArrayList<>();
        for(DirectKey key : sorted)
        {
            if(unique.isEmpty() || unique.getLast().epoch() != key.epoch() || !Arrays.equals(unique.getLast().key(), key.key()))
            {
                unique.add(key);
            }
        }

        keys = List.copyOf(unique);
    }

    /**
     * Returns the key of an epoch that new events use. It is the lowest of the epoch's keys, so every device of both
     * accounts picks the same one once it has seen the same rekeys.
     *
     * @param epoch The epoch.
     * @return The key, null if unknown.
     */
    public byte[] key(long epoch)
    {
        return this.keys.stream().filter(key -> key.epoch() == epoch).map(DirectKey::key).findFirst().orElse(null);
    }

    /**
     * Returns every key known for an epoch, for opening events sealed under any of them.
     *
     * @param epoch The epoch.
     * @return The keys, empty if unknown.
     */
    public List<byte[]> candidates(long epoch)
    {
        return this.keys.stream().filter(key -> key.epoch() == epoch).map(DirectKey::key).toList();
    }

    /**
     * Returns the key new events are sealed under, the chosen key of the highest epoch.
     *
     * @return The newest key.
     */
    public DirectKey current()
    {
        long epoch = this.keys.getLast().epoch();
        byte[] chosen = this.key(epoch);
        return this.keys.stream().filter(key -> key.epoch() == epoch && Arrays.equals(key.key(), chosen)).findFirst()
                .orElse(new DirectKey(epoch, chosen, 0));
    }

    /**
     * Returns whether the current key is older than the rekey policy allows. Sealed events are counted by the caller.
     *
     * @param now The time, in ms.
     * @return True if the chat is due for a rekey.
     */
    public boolean keyExpired(long now)
    {
        DirectKey current = this.current();
        return current.taken() > 0 && now - current.taken() >= REKEY_AFTER_MILLIS;
    }

    /**
     * Returns this chat with one more key, unless the epoch already holds it or holds {@link #MAX_EPOCH_KEYS} keys.
     *
     * @param epoch The epoch.
     * @param key The key.
     * @return The chat.
     */
    public DirectChat withKey(long epoch, byte[] key)
    {
        return this.withKey(new DirectKey(epoch, key));
    }

    /**
     * Returns this chat with one more key, unless the epoch already holds it or holds {@link #MAX_EPOCH_KEYS} keys.
     *
     * @param key The key.
     * @return The chat.
     */
    private DirectChat withKey(DirectKey key)
    {
        List<byte[]> held = this.candidates(key.epoch());
        if(held.size() >= MAX_EPOCH_KEYS || held.stream().anyMatch(other -> Arrays.equals(other, key.key())))
        {
            return this;
        }

        List<DirectKey> next = new ArrayList<>(this.keys);
        next.add(key);
        return new DirectChat(this.chatUuid, this.peer, next, this.state, this.initiator, this.created, this.alias, this.floor);
    }

    /**
     * Returns this chat without the keys a rekey replaced more than 30 days ago, so a stolen device does not open what was
     * recorded before.
     *
     * @param now The time, in ms.
     * @return The chat, this one if every key is still kept.
     */
    public DirectChat withoutOldKeys(long now)
    {
        long next = this.keys.stream().filter(key -> key.taken() > 0 && now - key.taken() > KEEP_REPLACED_MILLIS).mapToLong(DirectKey::epoch).max().orElse(0);
        return next <= this.keys.getFirst().epoch() ? this : new DirectChat(this.chatUuid, this.peer, this.keys, this.state, this.initiator, this.created,
                this.alias, next);
    }

    /**
     * Returns this chat in another state.
     *
     * @param next The state.
     * @return The chat.
     */
    public DirectChat withState(String next)
    {
        return new DirectChat(this.chatUuid, this.peer, this.keys, next, this.initiator, this.created, this.alias, this.floor);
    }

    /**
     * Merges another device's copy of this chat into this one, so concurrent writes lose no key and no state change.
     * The keys are joined and the further state wins, {@code pending} before {@code active} before the final states.
     *
     * @param other The other copy.
     * @return The merged chat.
     */
    public DirectChat merge(DirectChat other)
    {
        DirectChat merged = new DirectChat(this.chatUuid, this.peer, this.keys, this.state, this.initiator, this.created, this.alias,
                Math.max(this.floor, other.floor));
        for(DirectKey key : other.keys)
        {
            if(key.epoch() < merged.floor)
            {
                continue;
            }

            merged = merged.withKey(key);
        }

        return merged.withState(rank(other.state) > rank(this.state) ? other.state : this.state);
    }

    /**
     * Orders the states, the final ones last.
     *
     * @param state The state.
     * @return Its rank.
     */
    private static int rank(String state)
    {
        return switch(state == null ? "" : state)
        {
            case PENDING -> 0;
            case ACTIVE -> 1;
            case DECLINED, CLOSED -> 2;
            default -> -1;
        };
    }


    /**
     * A direct chat key.
     *
     * @param epoch The epoch, from 1.
     * @param key The 32 byte key.
     * @param taken When this account's devices took the key, 0 when unknown (records written before it was kept).
     */
    public record DirectKey(long epoch, byte[] key, long taken)
    {
        /**
         * Creates a key taken now.
         *
         * @param epoch The epoch, from 1.
         * @param key The 32 byte key.
         */
        public DirectKey(long epoch, byte[] key)
        {
            this(epoch, key, System.currentTimeMillis());
        }
    }
}
