package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.util.List;

public interface SpaceSubscriptionInterface
{
    /**
     * Returns the space.
     *
     * @return The space.
     */
    SpaceAddressInterface space();

    /**
     * Returns when the account followed the space.
     *
     * @return The time in milliseconds.
     */
    long added();

    /**
     * Returns the log head the account last verified.
     *
     * @return The head, null if none.
     */
    AccountLogHead logHead();

    /**
     * Returns a private space's nonce.
     *
     * @return The nonce, null for a public space.
     */
    byte[] nonce();

    /**
     * Returns a private space's secrets, by epoch.
     *
     * @return The secrets.
     */
    List<SpaceSecrets> secrets();

    /**
     * Returns a private space's owner secret, held by its owner only.
     *
     * @return The secret, null if not the owner.
     */
    byte[] ownerSecret();

    /**
     * Returns this subscription with another log head and other keys.
     *
     * @param head The log head.
     * @param secrets The secrets.
     * @param ownerSecret The owner secret, null if not the owner.
     * @return The subscription.
     */
    SpaceSubscriptionInterface withKeys(AccountLogHead head, List<SpaceSecrets> secrets, byte[] ownerSecret);
}
