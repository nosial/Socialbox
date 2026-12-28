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

import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.Algorithm;

import java.security.MessageDigest;
import java.util.Arrays;

public record TypedKey(Algorithm algorithm, byte[] raw)
{
    /**
     * Validates the key on construction.
     *
     * @throws SocialboxException If the algorithm is unknown or the key has the wrong length.
     */
    public TypedKey
    {
        if(algorithm == null || raw == null)
        {
            throw new CryptographyException("Typed keys require an algorithm and key bytes");
        }

        if(!algorithm.isPublicKey())
        {
            throw new CryptographyException(String.format("Unsupported key algorithm '%s'", algorithm));
        }

        if(raw.length != algorithm.getPublicKeyLength())
        {
            throw new CryptographyException(String.format("Invalid %s key length %d", algorithm, raw.length));
        }

        raw = raw.clone();
    }

    /**
     * Parses a typed key from its string form.
     *
     * @param value The typed key string, e.g. "ml-dsa-65:...".
     * @return The parsed key.
     * @throws SocialboxException If the key is malformed or unsupported.
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static TypedKey parse(String value)
    {
        if(value == null)
        {
            throw new CryptographyException("Typed key cannot be null");
        }

        int separator = value.indexOf(':');
        if(separator <= 0)
        {
            throw new CryptographyException("Typed key is missing its algorithm prefix");
        }

        try
        {
            return new TypedKey(Algorithm.parse(value.substring(0, separator)), Base64Url.decode(value.substring(separator + 1)));
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Typed key is not valid base64url", e);
        }
    }

    /**
     * Parses the private string form of a key pair, {@code <algorithm>:<base64url(seed)>}, where the seed is the
     * 32 byte private key every public key algorithm of the protocol derives its key pair from.
     *
     * @param value The private key string.
     * @return The algorithm and the seed.
     * @throws SocialboxException If the string is malformed or the seed has the wrong length.
     */
    public static PrivateSeed parsePrivate(String value)
    {
        int separator = value == null ? -1 : value.indexOf(':');
        if(separator <= 0)
        {
            throw new CryptographyException("Private key is missing its algorithm prefix");
        }

        Algorithm algorithm = Algorithm.parse(value.substring(0, separator));
        byte[] seed;
        try
        {
            seed = Base64Url.decode(value.substring(separator + 1));
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Private key is not valid base64url", e);
        }

        if(!algorithm.isPublicKey() || seed.length != Cryptography.SEED_LENGTH)
        {
            throw new CryptographyException(String.format("Invalid %s private key", algorithm.getName()));
        }

        return new PrivateSeed(algorithm, seed);
    }

    /**
     * Formats the private string form of a key pair.
     *
     * @param algorithm The algorithm.
     * @param seed The 32 byte seed.
     * @return The private key string.
     */
    public static String formatPrivate(Algorithm algorithm, byte[] seed)
    {
        return algorithm.getName() + ":" + Base64Url.encode(seed);
    }

    /**
     * Returns the fingerprint of the key, {@code SHA-256(str(algorithm) || lp(raw))}: the fixed-size handle DNS records
     * publish, pins hold and indexes use, since post-quantum keys are too long for any of them.
     *
     * @return The 32 byte fingerprint.
     */
    public byte[] fingerprint()
    {
        return Cryptography.hash(new LpWriter().key(this).toByteArray());
    }

    /**
     * Returns whether this key is of the given algorithm.
     *
     * @param algorithmName The algorithm name to compare.
     * @return True if the algorithm matches.
     */
    public boolean isAlgorithm(Algorithm algorithmName)
    {
        return this.algorithm == algorithmName;
    }

    /**
     * The algorithm and seed of a private key string.
     *
     * @param algorithm The algorithm.
     * @param seed The 32 byte seed.
     */
    public record PrivateSeed(Algorithm algorithm, byte[] seed)
    {
    }

    /**
     * Returns a copy of the raw key bytes.
     *
     * @return The raw key bytes.
     */
    @Override
    public byte[] raw()
    {
        return this.raw.clone();
    }

    /**
     * Returns the string form of this key.
     *
     * @return The typed key string.
     */
    @JsonValue
    @Override
    public String toString()
    {
        return this.algorithm.getName() + ":" + Base64Url.encode(this.raw);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean equals(Object other)
    {
        if(this == other)
        {
            return true;
        }

        if(!(other instanceof TypedKey(Algorithm otherAlgorithm, byte[] otherRaw)))
        {
            return false;
        }

        return this.algorithm.equals(otherAlgorithm) && MessageDigest.isEqual(this.raw, otherRaw);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int hashCode()
    {
        return 31 * this.algorithm.hashCode() + Arrays.hashCode(this.raw);
    }

}