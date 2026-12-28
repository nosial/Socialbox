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

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * What a sealed typing signal of a private or direct chat holds: who types, and when the signal was
 * made, so a receiver drops one the server held back or replayed. It is signed by a session of who types, so no other
 * member (who holds the same chat key) can make someone else appear to type, and then sealed under the chat's key
 *
 * @param chat The chat's address, or {@code direct:<chat_uuid>}.
 * @param from Who types.
 * @param type What it signals ({@code typing}).
 * @param time When it was made (ms).
 * @param signer The session key of who types.
 * @param signature The signature.
 */
public record ChatTyping(String chat, PeerAddress from, String type, long time, TypedKey signer, byte[] signature) implements SignedInterface
{
    /**
     * Creates a signed signal, made now.
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @param from Who types.
     * @param type What it signals.
     * @param session The session key pair of who types.
     * @return The signal.
     */
    public static ChatTyping create(String chat, PeerAddress from, String type, SigningKeyPair session)
    {
        long time = System.currentTimeMillis();
        return new ChatTyping(chat, from, type, time, session.publicKey(), session.sign(
                new ChatTyping(chat, from, type, time, session.publicKey(), new byte[0]).tbs())
        );
    }

    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.CHAT_TYPING)
                .str(this.chat)
                .str(this.from)
                .str(this.type)
                .integer(this.time)
                .key(this.signer)
                .toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        return this.chat != null && this.from != null && !this.from.isHost() && this.type != null && this.type.length() <= 32;
    }
}
