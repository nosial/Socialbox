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

import net.nosial.socialbox.interfaces.NamedEnumInterface;

import java.util.List;

public enum CryptographyRole implements NamedEnumInterface
{
    /**
     * Signatures: host keys, account keys, session keys.
     */
    SIGN(List.of(Algorithm.ML_DSA_65.getName())),

    /**
     * Key encapsulation: handshake ephemeral keys, session and account encryption keys.
     */
    KEX(List.of(Algorithm.X25519_MLKEM768.getName())),

    /**
     * Key derivation.
     */
    KDF(List.of(Algorithm.HKDF_SHA256.getName())),

    /**
     * Authenticated encryption.
     */
    AEAD(List.of(Algorithm.CHACHA20_POLY1305.getName())),

    /**
     * Hashing.
     */
    HASH(List.of(Algorithm.SHA256.getName())),

    /**
     * Message authentication.
     */
    MAC(List.of(Algorithm.HMAC_SHA256.getName())),

    /**
     * Password based key derivation.
     */
    PBKDF(List.of(Algorithm.ARGON2ID.getName()));

    private final List<String> supported;

    CryptographyRole(List<String> supported)
    {
        this.supported = supported;
    }

    /**
     * Returns the algorithm names this implementation supports for the role.
     *
     * @return The supported algorithm names.
     */
    public List<String> getSupported()
    {
        return this.supported;
    }

    /**
     * Returns whether the given algorithm is supported for this role.
     *
     * @param algorithm The algorithm name.
     * @return True if supported.
     */
    public boolean isSupported(String algorithm)
    {
        return this.supported.contains(algorithm);
    }
}
