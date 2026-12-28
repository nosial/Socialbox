/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.objects.cryptography;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.exceptions.CryptographyException;
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters;

/**
 * An X25519 + ML-KEM-768 hybrid key encapsulation key pair. The private key is its 32 byte seed; the expanded halves
 * are kept so decapsulation does not expand the seed again.
 */
public final class KeyExchangeKeyPair
{
    private final TypedKey publicKey;
    private final byte[] seed;
    private final MLKEMPrivateKeyParameters mlkem;
    private final byte[] x25519;

    /**
     * Creates a key pair; only {@link Cryptography} derives key pairs.
     *
     * @param publicKey The public key.
     * @param seed The 32 byte seed.
     * @param mlkem The expanded ML-KEM private key.
     * @param x25519 The X25519 private key.
     */
    public KeyExchangeKeyPair(TypedKey publicKey, byte[] seed, MLKEMPrivateKeyParameters mlkem, byte[] x25519)
    {
        this.publicKey = publicKey;
        this.seed = seed.clone();
        this.mlkem = mlkem;
        this.x25519 = x25519.clone();
    }

    /**
     * Generates a new random key pair.
     *
     * @return The new key pair.
     */
    public static KeyExchangeKeyPair generate()
    {
        return Cryptography.generateKeyExchangeKeyPair();
    }

    /**
     * Restores a key pair from its private string form ({@code x25519-mlkem768:<base64url(seed)>}).
     *
     * @param privateKey The private key string.
     * @return The restored key pair.
     */
    public static KeyExchangeKeyPair fromPrivateString(String privateKey)
    {
        TypedKey.PrivateSeed parsed = TypedKey.parsePrivate(privateKey);
        KeyExchangeKeyPair keyPair = Cryptography.keyExchangeKeyPairFromSeed(parsed.seed());
        if(keyPair.publicKey.algorithm() != parsed.algorithm())
        {
            throw new CryptographyException(String.format("'%s' is not a key encapsulation algorithm", parsed.algorithm().getName()));
        }

        return keyPair;
    }

    /**
     * Encapsulates a fresh shared secret to a public key.
     *
     * @param publicKey The recipient's public key.
     * @return The ciphertext and the shared secret.
     */
    public static Cryptography.Encapsulation encapsulate(TypedKey publicKey)
    {
        return Cryptography.encapsulate(publicKey);
    }

    /**
     * Decapsulates the shared secret of a ciphertext encapsulated to this key pair.
     *
     * @param ciphertext The ciphertext.
     * @return The shared secret.
     */
    public byte[] decapsulate(byte[] ciphertext)
    {
        return Cryptography.decapsulate(this, ciphertext);
    }

    /**
     * Returns the public key.
     *
     * @return The public key.
     */
    public TypedKey publicKey()
    {
        return this.publicKey;
    }

    /**
     * Returns a copy of the seed.
     *
     * @return The seed.
     */
    public byte[] seed()
    {
        return this.seed.clone();
    }

    /**
     * Returns the expanded ML-KEM private key, for {@link Cryptography} only.
     *
     * @return The ML-KEM private key.
     */
    public MLKEMPrivateKeyParameters mlkem()
    {
        return this.mlkem;
    }

    /**
     * Returns a copy of the X25519 private key, for {@link Cryptography} only.
     *
     * @return The X25519 private key.
     */
    public byte[] x25519()
    {
        return this.x25519.clone();
    }

    /**
     * Returns the private key in its string form.
     *
     * @return The private key string.
     */
    public String toPrivateString()
    {
        return TypedKey.formatPrivate(this.publicKey.algorithm(), this.seed);
    }

    /**
     * Returns a representation that never contains the private key.
     *
     * @return The public key string.
     */
    @Override
    public String toString()
    {
        return "KeyExchangeKeyPair[" + this.publicKey + "]";
    }
}
