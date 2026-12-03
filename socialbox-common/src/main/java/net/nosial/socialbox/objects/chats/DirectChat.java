package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.addresses.PeerAddress;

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
     * Normalizes the keys.
     */
    public DirectChat
    {
        keys = keys == null ? List.of() : List.copyOf(keys);
    }

    /**
     * Returns the key of an epoch.
     *
     * @param epoch The epoch.
     * @return The key, null if unknown.
     */
    public byte[] key(long epoch)
    {
        return this.keys.stream().filter(key -> key.epoch() == epoch).map(DirectKey::key).findFirst().orElse(null);
    }

    /**
     * Returns the newest key.
     *
     * @return The newest key.
     */
    public DirectKey current()
    {
        return this.keys.getLast();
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
