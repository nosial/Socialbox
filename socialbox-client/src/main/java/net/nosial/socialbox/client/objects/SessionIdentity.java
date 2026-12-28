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

package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;

/**
 * The keys of one session of an account. The signing key identifies the session and proves its handshakes, and the key
 * exchange key is the one secrets are sealed to. The account log lists the session by its signing key. The same keys
 * sign in to other servers as the same session.
 *
 * @param address The account.
 * @param signingKeyPair The session's signing key pair.
 * @param kexKeyPair The session's key exchange key pair.
 */
public record SessionIdentity(PeerAddress address, SigningKeyPair signingKeyPair, KeyExchangeKeyPair kexKeyPair)
{
    /**
     * Generates the keys of a new session.
     *
     * @param address The account.
     * @return The session keys.
     */
    public static SessionIdentity generate(PeerAddress address)
    {
        return new SessionIdentity(address, SigningKeyPair.generate(), KeyExchangeKeyPair.generate());
    }
}
