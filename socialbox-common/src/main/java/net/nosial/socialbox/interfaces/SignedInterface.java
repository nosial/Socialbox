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

package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.objects.cryptography.TypedKey;

public interface SignedInterface
{
    /**
     * Returns the bytes covered by the signature.
     *
     * @return The signing input.
     */
    byte[] tbs();

    /**
     * Returns the key that signed the object.
     *
     * @return The signing key.
     */
    TypedKey signer();

    /**
     * Returns the signature.
     *
     * @return The signature.
     */
    byte[] signature();

    /**
     * Returns the hash that identifies the signed object: {@code H(lp(signed bytes))}. Objects that
     * refer to another signed object (a chain, a nested object) write this hash. Signing the same bytes again gives another
     * signature and the same hash, so knowing the hash never replaces checking the signature of a copy.
     *
     * @return The hash.
     */
    default byte[] hash()
    {
        return Cryptography.hash(new LpWriter().lp(this.tbs()).toByteArray());
    }

    /**
     * Returns whether the object has the structure its type requires, before any signature is checked. Objects
     * received from a peer are checked with {@link #verifySignature()}, which includes this check.
     *
     * @return True if well formed.
     */
    default boolean isWellFormed()
    {
        return true;
    }

    /**
     * Verifies the object: its structure, an ML-DSA-65 signer, and the signature over {@link #tbs()}. Implementations
     * add their own structural rules by overriding {@link #isWellFormed()}, never this method.
     *
     * @return True if well formed and the signature is valid.
     */
    default boolean verifySignature()
    {
        TypedKey signer = this.signer();
        byte[] signature = this.signature();
        return this.isWellFormed() && signer != null && signer.isAlgorithm(Algorithm.ML_DSA_65) && signature != null && Cryptography.verify(signer, this.tbs(), signature);
    }
}
