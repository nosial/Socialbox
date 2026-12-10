package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * A direct chat's sealed typing signal handed from the sender's server to the recipient's, many to
 * one {@code chatsDeliverSignal} call. It is pushed to the recipient's live connections and never stored.
 *
 * @param sender The account that signals, of the delivering domain.
 * @param recipient The account of the receiving server.
 * @param chatUuid The direct chat.
 * @param type What it signals, null for typing.
 * @param sealed The signal, sealed under the chat's key.
 */
public record DirectSignal(PeerAddress sender, PeerAddress recipient, UUID chatUuid, String type, byte[] sealed)
{
    public static final int MAX_SEALED = Long.BYTES + 8192 + Cryptography.SEAL_OVERHEAD;
    public static final int MAX_PER_CALL = 256;
    public static final int MAX_TYPE = 32;

    /**
     * Returns whether the signal is well formed.
     *
     * @return True if every part is there and within bounds.
     */
    public boolean isWellFormed()
    {
        return this.sender != null && this.recipient != null && this.chatUuid != null && this.sealed != null && this.sealed.length > 0 &&
                this.sealed.length <= MAX_SEALED && Validate.optionalText(this.type, MAX_TYPE);
    }
}
