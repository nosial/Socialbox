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

package net.nosial.socialbox.enums.cryptography;

import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum Algorithm implements NamedEnumInterface
{
    /**
     * ML-DSA-65 signatures (FIPS 204, pure, empty context), NIST security category 3. The private key is the 32 byte
     * seed {@code xi} of {@code ML-DSA.KeyGen_internal}; 1952 byte public key, 3309 byte signature.
     */
    ML_DSA_65("ml-dsa-65", 1952, 3309),

    /**
     * Hybrid key encapsulation of ML-KEM-768 (FIPS 203) and X25519 (RFC 7748): secure while either one holds. The
     * private key is a 32 byte seed; the public key is {@code mlkem768_pk (1184) || x25519_pk (32)} and the
     * ciphertext {@code mlkem768_ct (1088) || x25519_ephemeral_pk (32)}. The shared secret combines both halves with
     * HKDF, bound to the ciphertext and the public key.
     */
    X25519_MLKEM768("x25519-mlkem768", 1216, 1120),

    /**
     * HKDF with HMAC-SHA256 (RFC 5869).
     */
    HKDF_SHA256("hkdf-sha256"),

    /**
     * ChaCha20-Poly1305, IETF variant (RFC 8439). 32 byte key, 12 byte nonce, 16 byte tag appended to the ciphertext.
     */
    CHACHA20_POLY1305("chacha20-poly1305"),

    /**
     * SHA-256 (FIPS 180-4).
     */
    SHA256("sha256"),

    /**
     * HMAC-SHA256 (RFC 2104).
     */
    HMAC_SHA256("hmac-sha256"),

    /**
     * Argon2id (RFC 9106) with 3 passes, 64 MiB and one lane.
     */
    ARGON2ID("argon2id");

    private final String name;
    private final int publicKeyLength;
    private final int outputLength;

    Algorithm(String name)
    {
        this(name, 0, 0);
    }

    Algorithm(String name, int publicKeyLength, int outputLength)
    {
        this.name = name;
        this.publicKeyLength = publicKeyLength;
        this.outputLength = outputLength;
    }

    @Override
    public String getName()
    {
        return this.name;
    }

    /**
     * Returns the algorithm, e.g. "ml-dsa-65". Algorithms travel as their names, so a server can name
     * one this code does not know and be refused instead of misread.
     *
     * @param name The algorithm name.
     * @return The algorithm.
     * @throws CryptographyException If no algorithm has the name.
     */
    public static Algorithm parse(String name)
    {
        Algorithm algorithm = NamedEnumInterface.fromName(Algorithm.class, name);
        if(algorithm == null)
        {
            throw new CryptographyException(String.format("Unsupported key algorithm '%s'", name));
        }

        return algorithm;
    }

    /**
     * Returns whether this algorithm has public keys (a signature or key encapsulation algorithm).
     *
     * @return True for public key algorithms.
     */
    public boolean isPublicKey()
    {
        return this.publicKeyLength > 0;
    }

    /**
     * Returns the length of a raw public key.
     *
     * @return The length in bytes, 0 for algorithms without public keys.
     */
    public int getPublicKeyLength()
    {
        return this.publicKeyLength;
    }

    /**
     * Returns the length of a signature (signature algorithms) or a ciphertext (key encapsulation algorithms).
     *
     * @return The length in bytes, 0 for algorithms without public keys.
     */
    public int getOutputLength()
    {
        return this.outputLength;
    }
}
