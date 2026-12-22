package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.objects.cryptography.SealedKey;

/**
 * The secret of a direct chat's rekey, sealed to one account's encryption key of a generation. The next key is derived
 * from the current one and this secret, so the current key alone never reveals it.
 *
 * @param generation The recipient account's encryption generation the seal is made to.
 * @param seal The sealed secret, naming the recipient account.
 * @param check The commitment to the secret, the same in both seals of a rekey, so both accounts derive the same key.
 */
public record ChatRekeySeal(int generation, SealedKey seal, byte[] check)
{
    /**
     * Returns whether the seal is well formed.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.generation > 0 && this.seal != null && this.seal.recipient() != null && this.seal.encapsulation() != null && this.seal.wrappedKey() != null &&
                this.check != null && this.check.length == Cryptography.HASH_LENGTH;
    }
}
