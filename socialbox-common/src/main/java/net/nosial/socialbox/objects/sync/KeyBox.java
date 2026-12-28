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

package net.nosial.socialbox.objects.sync;

import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * The root secrets of every generation up to {@code generation}, sealed to one recipient: a session (identified by
 * its signing key and sealed to its kex key) or the account (sealed to the account kex key). Only the newest box of
 * each recipient matters, since it carries every generation. A client accepts a box only if each secret in it derives
 * the encryption key the account log lists for its generation, so a server cannot plant a secret it knows.
 *
 * @param recipient The recipient: a session's signing key, or the account kex key.
 * @param generation The newest generation in the box.
 * @param chain The account's root chain, newest first (filled by the server when a session fetches its box).
 * @param box The sealed secrets.
 */
public record KeyBox(TypedKey recipient, long generation, SealedKey box, List<RootLink> chain)
{
    /**
     * Creates a box without the chain (as sent in an account log append).
     *
     * @param recipient The recipient.
     * @param generation The generation.
     * @param box The sealed newest root secret.
     */
    public KeyBox(TypedKey recipient, long generation, SealedKey box)
    {
        this(recipient, generation, box, null);
    }

    /**
     * Normalizes the chain.
     */
    public KeyBox
    {
        chain = chain == null ? List.of() : List.copyOf(chain);
    }
}
