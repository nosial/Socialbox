package net.nosial.socialbox.client.integration.support;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * A registered test user with their identity file (account key) and a connected, authenticated client.
 *
 * @param identity The identity.
 * @param client The client.
 * @param recoveryCode The recovery code it was registered with.
 */
public record TestUser(IdentityFile identity, SocialboxClient client, String recoveryCode)
{
    /**
     * Returns the user's address.
     *
     * @return The address.
     */
    public PeerAddress address()
    {
        return this.identity.address();
    }
}
