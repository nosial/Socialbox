package net.nosial.socialbox.client.abstracts;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;

public abstract class AbstractSpaceMethods extends AbstractMethods
{
    /**
     * The most private spaces whose replay is kept between reads (the least recently read are replayed from the start).
     */
    protected static final int MAX_REPLAYS = 64;

    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    protected AbstractSpaceMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Returns the client of a space's origin, which is this one for local spaces and otherwise this session signed in
     * there.
     *
     * @param space The space.
     * @return The client.
     */
    protected SocialboxClient origin(SpaceAddressInterface space)
    {
        return this.client.forDomain(space.domain());
    }

    /**
     * Returns this account.
     *
     * @return The address.
     */
    protected PeerAddress self()
    {
        return this.client.requireAddress();
    }

    /**
     * Returns the key this session signs with.
     *
     * @return The key pair.
     */
    protected SigningKeyPair session()
    {
        return this.client.getIdentityKeyPair();
    }

    /**
     * Refuses to create a space as a bot. Bots create no spaces (bots function set, section 4), and the origin of a
     * private one cannot tell who created it, so the client refuses for it.
     */
    protected void requireNotBot()
    {
        if(this.self().isBot())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Bots never create spaces");
        }
    }
}
