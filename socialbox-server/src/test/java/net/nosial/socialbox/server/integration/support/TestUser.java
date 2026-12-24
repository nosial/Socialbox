package net.nosial.socialbox.server.integration.support;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.objects.addresses.PeerAddress;

public record TestUser(IdentityFile identity, SocialboxClient client, String recoveryCode)
{
    public PeerAddress address()
    {
        return this.identity.address();
    }
}
