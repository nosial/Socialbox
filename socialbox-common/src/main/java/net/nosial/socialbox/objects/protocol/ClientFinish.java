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

package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * The body of the client's finish, which says who the session is and proves it.
 *
 * @param identifyAs The address the session acts as, null for anonymous sessions.
 * @param identityKey The session's signing key (a user's session key or a server's host key), null for anonymous.
 * @param genesis The first entry of the account log, sent by clients holding the account key so a new account can be
 *                registered; ignored for existing accounts.
 * @param renews The session this one continues, null for a new one.
 * @param visit What lets the server of another domain ask about the session at home, null anywhere else. It is signed on its own.
 * @param clientName The client software name.
 * @param clientVersion The client software version.
 * @param signature The identity key's signature over the handshake, null for anonymous.
 * @param accountProof The account key's signature over the handshake, null without the identity file.
 */
public record ClientFinish(PeerAddress identifyAs, TypedKey identityKey, AccountLogEntry genesis, UUID renews, Visit visit, String clientName, String clientVersion,
                           byte[] signature, byte[] accountProof)
{
    /**
     * Returns the hash of everything the finish claims, which both of its signatures cover.
     *
     * @return The 32 byte hash.
     */
    public byte[] hash()
    {
        LpWriter writer = new LpWriter().str(this.identifyAs == null ? "" : this.identifyAs.toString())
                .key(this.identityKey)
                .lp(this.genesis == null ? new byte[0] : this.genesis.hash());
        writer = this.renews == null ? writer.lp(new byte[0]) : writer.uuid(this.renews);
        return Cryptography.hash(writer.str(this.clientName).str(this.clientVersion).toByteArray());
    }

    /**
     * Returns this finish with its signatures.
     *
     * @param signature The identity key's signature.
     * @param accountProof The account key's signature, may be null.
     * @return The signed finish.
     */
    public ClientFinish signed(byte[] signature, byte[] accountProof)
    {
        return new ClientFinish(this.identifyAs, this.identityKey, this.genesis, this.renews, this.visit, this.clientName, this.clientVersion, signature, accountProof);
    }
}
