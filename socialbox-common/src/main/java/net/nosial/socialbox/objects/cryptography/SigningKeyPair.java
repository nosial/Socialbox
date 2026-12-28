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
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;

public final class SigningKeyPair
{
    private final TypedKey publicKey;
    private final byte[] seed;
    private final MLDSAPrivateKeyParameters expanded;

    /**
     * Creates a key pair; only {@link Cryptography} derives key pairs.
     *
     * @param publicKey The public key.
     * @param seed The 32 byte seed.
     * @param expanded The expanded private key of the seed.
     */
    public SigningKeyPair(TypedKey publicKey, byte[] seed, MLDSAPrivateKeyParameters expanded)
    {
        this.publicKey = publicKey;
        this.seed = seed.clone();
        this.expanded = expanded;
    }

    /**
     * Generates a new random signing key pair.
     *
     * @return The new key pair.
     */
    public static SigningKeyPair generate()
    {
        return Cryptography.generateSigningKeyPair();
    }

    /**
     * Restores a key pair from its private string form ({@code ml-dsa-65:<base64url(seed)>}).
     *
     * @param privateKey The private key string.
     * @return The restored key pair.
     */
    public static SigningKeyPair fromPrivateString(String privateKey)
    {
        TypedKey.PrivateSeed parsed = TypedKey.parsePrivate(privateKey);
        SigningKeyPair keyPair = Cryptography.signingKeyPairFromSeed(parsed.seed());
        if(keyPair.publicKey.algorithm() != parsed.algorithm())
        {
            throw new CryptographyException(String.format("'%s' is not a signing algorithm", parsed.algorithm().getName()));
        }

        return keyPair;
    }

    /**
     * Signs the given data.
     *
     * @param data The data to sign.
     * @return The signature.
     */
    public byte[] sign(byte[] data)
    {
        return Cryptography.sign(this, data);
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
     * Returns the expanded private key, for {@link Cryptography} only.
     *
     * @return The expanded private key.
     */
    public MLDSAPrivateKeyParameters expanded()
    {
        return this.expanded;
    }

    /**
     * Returns the private key in its string form ({@code ml-dsa-65:<base64url(seed)>}).
     *
     * @return The private key string.
     */
    public String toPrivateString()
    {
        return TypedKey.formatPrivate(this.publicKey.algorithm(), this.seed);
    }

    /**
     * Returns a representation that never contains the seed.
     *
     * @return The public key string.
     */
    @Override
    public String toString()
    {
        return "SigningKeyPair[" + this.publicKey + "]";
    }
}
