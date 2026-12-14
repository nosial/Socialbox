package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.server.HostKeyEndorsement;
import net.nosial.socialbox.server.classes.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * The {@code cryptography} section.
 *
 * @param hostKeyPair The host key pair the server signs with.
 * @param hostKeyExpires The expiry of the host key in seconds since the epoch, 0 for never.
 * @param additionalHostKeys Further public host keys still published during a rotation.
 * @param previousHostKeyPairs Host key pairs this domain used before. They no longer sign anything but endorsements
 *                             of the published keys, which let servers and clients that pinned an old key accept the
 *                             new one. To rotate, move the old private key here, set the new one as
 *                             {@code host_private_key}, and publish both public keys in DNS until every peer has seen
 *                             the new key.
 */
public record CryptographyConfiguration(SigningKeyPair hostKeyPair, long hostKeyExpires, List<HostKey> additionalHostKeys,
                                        List<SigningKeyPair> previousHostKeyPairs)
{
    /**
     * Loads the section.
     *
     * @return The section.
     * @throws IllegalStateException If the host key is missing or invalid.
     */
    public static CryptographyConfiguration load()
    {
        String privateKey = Configuration.getString("cryptography.host_private_key");
        if(privateKey.isEmpty())
        {
            throw new IllegalStateException("cryptography.host_private_key (SB_CRYPTOGRAPHY_HOST_PRIVATE_KEY) must be set; generate one with 'generate-host-key'");
        }

        SigningKeyPair hostKeyPair;
        try
        {
            hostKeyPair = SigningKeyPair.fromPrivateString(privateKey);
        }
        catch(RuntimeException e)
        {
            throw new IllegalStateException("cryptography.host_private_key is not a valid ml-dsa-65 private key", e);
        }

        List<HostKey> additional = new ArrayList<>();
        for(String key : Configuration.getString("cryptography.additional_host_keys").split(","))
        {
            if(!key.isBlank())
            {
                additional.add(HostKey.parse(key.trim()));
            }
        }

        List<SigningKeyPair> previous = new ArrayList<>();
        for(String key : Configuration.getString("cryptography.previous_host_private_keys").split(","))
        {
            if(!key.isBlank())
            {
                try
                {
                    previous.add(SigningKeyPair.fromPrivateString(key.trim()));
                }
                catch(RuntimeException e)
                {
                    throw new IllegalStateException("cryptography.previous_host_private_keys holds an invalid ml-dsa-65 private key", e);
                }
            }
        }

        return new CryptographyConfiguration(hostKeyPair, Configuration.getLong("cryptography.host_key_expires"), List.copyOf(additional),
                List.copyOf(previous));
    }

    /**
     * Returns every published host key, the signing key first and then the additional keys.
     *
     * @return The published host keys.
     */
    public List<HostKey> getPublishedKeys()
    {
        List<HostKey> keys = new ArrayList<>();
        keys.add(new HostKey(this.hostKeyPair.publicKey(), this.hostKeyExpires));
        keys.addAll(this.additionalHostKeys);
        return List.copyOf(keys);
    }

    /**
     * Endorses every published key with every previous host key, and the additional keys with the current key.
     *
     * @param domain The domain.
     * @return The endorsements.
     */
    public List<HostKeyEndorsement> endorse(String domain)
    {
        List<HostKeyEndorsement> endorsements = new ArrayList<>();
        for(HostKey published : this.getPublishedKeys())
        {
            for(SigningKeyPair previous : this.previousHostKeyPairs)
            {
                if(!previous.publicKey().equals(published.key()))
                {
                    endorsements.add(HostKeyEndorsement.create(domain, published.key(), previous));
                }
            }

            if(!published.key().equals(this.hostKeyPair.publicKey()))
            {
                endorsements.add(HostKeyEndorsement.create(domain, published.key(), this.hostKeyPair));
            }
        }

        return List.copyOf(endorsements);
    }
}
