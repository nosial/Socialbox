package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.Algorithms;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.TypedKey;

public final class SealCryptography
{
    private static final byte[] ZERO_NONCE = new byte[Cryptography.NONCE_LENGTH];

    /**
     * Seals a secret to one account.
     *
     * @param label The domain separation label of the kind of seal, for example the label of the kind of secret being sealed.
     * @param context The bytes the seal is bound to.
     * @param recipient The account the seal is for.
     * @param encryptionKey The recipient's encryption public key.
     * @param secret The secret to seal.
     * @return The seal.
     * @throws SocialboxException If the encryption key is not a key encapsulation key.
     */
    public static SealedKey seal(DomainLabel label, byte[] context, PeerAddress recipient, TypedKey encryptionKey, byte[] secret)
    {
        if(encryptionKey == null || !encryptionKey.isAlgorithm(Algorithms.X25519_MLKEM768))
        {
            throw new CryptographyException(recipient + " has no encryption key");
        }

        Cryptography.Encapsulation encapsulation = Cryptography.encapsulate(encryptionKey);
        byte[] wrappingKey = wrappingKey(label, context, recipient, encapsulation.ciphertext(), encryptionKey, encapsulation.secret());
        return new SealedKey(recipient, encapsulation.ciphertext(), Cryptography.encrypt(wrappingKey, ZERO_NONCE, secret, context));
    }

    /**
     * Opens a seal addressed to this account.
     *
     * @param label The domain separation label the seal was made with.
     * @param context The bytes the seal is bound to.
     * @param seal The seal.
     * @param encryptionKeyPair The recipient's encryption key pair.
     * @return The secret.
     * @throws SocialboxException If the seal does not open.
     */
    public static byte[] unseal(DomainLabel label, byte[] context, SealedKey seal, KeyExchangeKeyPair encryptionKeyPair)
    {
        if(seal == null || seal.encapsulation() == null || seal.wrappedKey() == null)
        {
            throw new CryptographyException("Missing seal");
        }

        byte[] wrappingKey = wrappingKey(label, context, seal.recipient(), seal.encapsulation(), encryptionKeyPair.publicKey(), encryptionKeyPair.decapsulate(seal.encapsulation()));
        return Cryptography.decrypt(wrappingKey, ZERO_NONCE, seal.wrappedKey(), context);
    }

    /**
     * Derives the key that wraps a secret for one recipient.
     *
     * @param label The domain separation label.
     * @param context The bytes the seal is bound to.
     * @param recipient The recipient.
     * @param encapsulation The key encapsulation ciphertext.
     * @param encryptionKey The recipient's encryption public key.
     * @param secret The shared secret.
     * @return The wrapping key.
     */
    private static byte[] wrappingKey(DomainLabel label, byte[] context, PeerAddress recipient, byte[] encapsulation, TypedKey encryptionKey, byte[] secret)
    {
        return Cryptography.deriveKey(label, new LpWriter().lp(context).str(recipient.toString()).lp(encapsulation).key(encryptionKey).toByteArray(), secret);
    }
}
