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

package net.nosial.socialbox.classes.protocol;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.server.ServerHello;

public final class Transcript
{
    /**
     * Computes the transcript hash of a handshake.
     *
     * @param clientHello The client hello.
     * @param serverHello The server hello (its signature is not part of the transcript).
     * @return The 32 byte transcript hash.
     */
    public static byte[] compute(ClientHello clientHello, ServerHello serverHello)
    {
        LpWriter writer = LpWriter.label(DomainLabel.TRANSCRIPT).str(clientHello.version());
        clientHello.crypto().writeTo(writer);
        writer.key(clientHello.ephemeralKey())
                .str(clientHello.serverDomain())
                .uuid(serverHello.sessionUuid())
                .lp(serverHello.encapsulation() == null ? new byte[0] : serverHello.encapsulation())
                .key(serverHello.hostKey());
        return Cryptography.hash(writer.toByteArray());
    }

    /**
     * Returns the input the server's hello signature covers.
     *
     * @param transcript The transcript hash.
     * @return The signing input.
     */
    public static byte[] serverSignatureInput(byte[] transcript)
    {
        return LpWriter.label(DomainLabel.SERVER_HELLO).lp(transcript).toByteArray();
    }

    /**
     * Returns the input the client's finish signature covers.
     *
     * @param transcript The transcript hash.
     * @param finish The finish, whose claims the signature covers.
     * @return The signing input.
     */
    public static byte[] finishSignatureInput(byte[] transcript, ClientFinish finish)
    {
        return LpWriter.label(DomainLabel.CLIENT_FINISH).lp(transcript).lp(finish.hash()).toByteArray();
    }

    /**
     * Returns the input the account key signs in a finish, which proves a sign-in from a session the account log does
     * not list yet holds the identity file.
     *
     * @param transcript The transcript hash.
     * @param finish The finish, whose claims the signature covers.
     * @return The signing input.
     */
    public static byte[] accountProofInput(byte[] transcript, ClientFinish finish)
    {
        return LpWriter.label(DomainLabel.ACCOUNT_PROOF).lp(transcript).lp(finish.hash()).toByteArray();
    }
}
