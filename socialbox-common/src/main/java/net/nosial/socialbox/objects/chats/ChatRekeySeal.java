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
