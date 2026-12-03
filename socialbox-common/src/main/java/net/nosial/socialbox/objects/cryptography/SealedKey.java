package net.nosial.socialbox.objects.cryptography;

import net.nosial.socialbox.enums.cryptography.Algorithms;
import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * A secret sealed to one account: a key encapsulation to the account's encryption key and the secret wrapped under
 * the key derived from it.
 *
 * @param recipient The account the seal is for.
 * @param encapsulation The key encapsulation ciphertext.
 * @param wrappedKey The wrapped secret with its AEAD tag.
 */
public record SealedKey(PeerAddress recipient, byte[] encapsulation, byte[] wrappedKey)
{
    /**
     * Returns whether every field is present and the encapsulation has the length of a hybrid KEM ciphertext.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.recipient != null && !this.recipient.isHost() && this.encapsulation != null &&
                this.encapsulation.length == Algorithms.X25519_MLKEM768.getOutputLength() && this.wrappedKey != null && this.wrappedKey.length > 0;
    }
}
