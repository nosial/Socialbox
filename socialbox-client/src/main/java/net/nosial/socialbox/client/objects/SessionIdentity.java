package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;

/**
 * The keys of one session of an account. The signing key identifies the session and proves its handshakes, and the key
 * exchange key is the one secrets are sealed to. The account log lists the session by its signing key. The same keys
 * sign in to other servers as the same session.
 *
 * @param address The account.
 * @param signingKeyPair The session's signing key pair.
 * @param kexKeyPair The session's key exchange key pair.
 */
public record SessionIdentity(PeerAddress address, SigningKeyPair signingKeyPair, KeyExchangeKeyPair kexKeyPair)
{
    /**
     * Generates the keys of a new session.
     *
     * @param address The account.
     * @return The session keys.
     */
    public static SessionIdentity generate(PeerAddress address)
    {
        return new SessionIdentity(address, SigningKeyPair.generate(), KeyExchangeKeyPair.generate());
    }
}
