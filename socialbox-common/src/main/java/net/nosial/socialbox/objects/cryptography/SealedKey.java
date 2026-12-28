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

import net.nosial.socialbox.enums.cryptography.Algorithm;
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
                this.encapsulation.length == Algorithm.X25519_MLKEM768.getOutputLength() && this.wrappedKey != null && this.wrappedKey.length > 0;
    }
}
