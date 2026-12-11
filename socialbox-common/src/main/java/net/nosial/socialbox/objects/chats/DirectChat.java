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
 */
public record DirectChat(UUID chatUuid, PeerAddress peer, List<DirectKey> keys, String state, boolean initiator, long created, Alias alias)
{
    /**
     * A chat waiting for the peer's answer.
     */
    public static final String PENDING = "pending";

    /**
     * A chat both accounts take part in.
     */
    public static final String ACTIVE = "active";

    /**
     * A chat the peer declined.
     */
    public static final String DECLINED = "declined";

    /**
     * A chat this account closed.
     */
    public static final String CLOSED = "closed";

    /**
     * The most keys kept for one epoch. Both accounts, or two devices of one, may rekey to the same epoch at once.
     */
    public static final int MAX_EPOCH_KEYS = 8;

    /**
     * Normalizes the keys, ordered by epoch and then by key bytes (unsigned), without repeats.
     */
    public DirectChat
    {
        List<DirectKey> sorted = new ArrayList<>(keys == null ? List.of() : keys);
        sorted.sort(Comparator.comparingLong(DirectKey::epoch).thenComparing(DirectKey::key, Arrays::compareUnsigned));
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
        return new DirectKey(epoch, this.key(epoch));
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
        List<byte[]> held = this.candidates(epoch);
        if(held.size() >= MAX_EPOCH_KEYS || held.stream().anyMatch(other -> Arrays.equals(other, key)))
        {
            return this;
        }

        List<DirectKey> next = new ArrayList<>(this.keys);
        next.add(new DirectKey(epoch, key));
        return new DirectChat(this.chatUuid, this.peer, next, this.state, this.initiator, this.created, this.alias);
    }

    /**
     * Returns this chat in another state.
     *
     * @param next The state.
     * @return The chat.
     */
    public DirectChat withState(String next)
    {
        return new DirectChat(this.chatUuid, this.peer, this.keys, next, this.initiator, this.created, this.alias);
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
        DirectChat merged = this;
        for(DirectKey key : other.keys)
        {
            merged = merged.withKey(key.epoch(), key.key());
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
     */
    public record DirectKey(long epoch, byte[] key)
    {
    }
}
