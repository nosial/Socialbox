package net.nosial.socialbox.objects.cryptography;

import net.nosial.socialbox.enums.cryptography.Algorithms;
import net.nosial.socialbox.objects.addresses.PeerAddress;

public record SealedKey(PeerAddress recipient, TypedKey ephemeralKey, byte[] wrappedKey)
{
    /**
     * Returns whether every field is present and the ephemeral key is an X25519 key.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.recipient != null && !this.recipient.isHost() && this.ephemeralKey != null && this.ephemeralKey.isAlgorithm(Algorithms.X25519) &&
                this.wrappedKey != null && this.wrappedKey.length > 0;
    }
}
