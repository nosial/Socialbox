package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceSubscriptionInterface;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.util.List;

/**
 * A group chat the account takes part in, one record of the sealed {@code chats.subscriptions} collection, so every
 * device follows the same chats and the account's own server never learns which.
 *
 * @param chat The chat.
 * @param added When it was followed (ms).
 * @param logHead The pinned head of the chat's log, null if not seen yet.
 * @param nonce A private chat's creation nonce, null otherwise.
 * @param secrets A private chat's secrets, empty otherwise.
 * @param ownerSecret A private chat's owner secret, held only while this account owns it.
 */
public record ChatSubscription(ChatAddress chat, long added, AccountLogHead logHead, byte[] nonce, List<SpaceSecrets> secrets, byte[] ownerSecret) implements SpaceSubscriptionInterface
{
    /**
     * Normalizes the secrets.
     */
    public ChatSubscription
    {
        secrets = secrets == null ? List.of() : List.copyOf(secrets);
    }

    @Override
    public SpaceAddressInterface space()
    {
        return this.chat;
    }

    @Override
    public ChatSubscription withKeys(AccountLogHead head, List<SpaceSecrets> secrets, byte[] ownerSecret)
    {
        return new ChatSubscription(this.chat, this.added, head, this.nonce, secrets, ownerSecret);
    }
}
