package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.util.List;

public interface SpaceInviteInterface
{
    /**
     * Returns the space.
     *
     * @return The space, null if the message names none.
     */
    SpaceAddressInterface space();

    /**
     * Returns the space's nonce.
     *
     * @return The nonce.
     */
    byte[] nonce();

    /**
     * Returns the secrets sent, by epoch.
     *
     * @return The secrets.
     */
    List<SpaceSecrets> secrets();

    /**
     * Returns the log head the sender saw.
     *
     * @return The head.
     */
    AccountLogHead logHead();

    /**
     * Returns the owner secret, sent only when the space is handed over.
     *
     * @return The secret, null otherwise.
     */
    byte[] ownerSecret();
}
