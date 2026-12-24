package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * The account a new install was linked to. The user confirms the address before the install signs in with it.
 *
 * @param session The new session's keys and the account's address.
 * @param origin The address the account was created with.
 * @param head The head of the account's log that lists the session.
 * @param passwordKey What the account's password is used together with, needed only until the install is signed in.
 */
public record LinkedAccount(SessionIdentity session, PeerAddress origin, AccountLogHead head, byte[] passwordKey)
{
    /**
     * Returns the account's address, to show before signing in.
     *
     * @return The address.
     */
    public PeerAddress address()
    {
        return this.session.address();
    }
}
