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

package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * A root secret generation as the account log describes it.
 *
 * @param number The generation number, starting at 1.
 * @param encryptionKey The account encryption key derived from the generation's vault secret.
 * @param rootCheck What shows a root secret to be this generation's.
 * @param members The signing keys of the sessions the generation includes.
 * @param signer The key that started the generation: the account key or a session key.
 * @param time When the generation started (ms).
 * @param chainFrom The generation whose root secret this one's link seals: the one before it, or an older one the account key
 *                  chose to step over generations that do not open (those are void).
 */
public record Generation(int number, TypedKey encryptionKey, byte[] rootCheck, List<TypedKey> members, TypedKey signer, long time, int chainFrom)
{
    /**
     * Returns whether the generation includes a session.
     *
     * @param signingKey The session's signing key.
     * @return True if included.
     */
    public boolean includes(TypedKey signingKey)
    {
        return this.members.contains(signingKey);
    }
}
