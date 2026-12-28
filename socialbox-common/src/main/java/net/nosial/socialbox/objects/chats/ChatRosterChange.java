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
import net.nosial.socialbox.enums.chats.ChatRosterEventType;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * One change of a public group chat's roster: an account joined or left by itself, and signed
 * that with its session. Changes travel in a {@link ChatRosterBatch}, which the origin signs too, so the origin can
 * neither invent a join or leave nor alter one.
 *
 * @param chat The chat.
 * @param type What happened.
 * @param account The account that joined or left.
 * @param time When it signed the change (ms).
 * @param signer The account's session key.
 * @param signature The signature.
 */
public record ChatRosterChange(ChatAddress chat, ChatRosterEventType type, PeerAddress account, long time, TypedKey signer, byte[] signature) implements SignedInterface
{
    /**
     * Signs a change.
     *
     * @param chat The chat.
     * @param type What happens.
     * @param account The account.
     * @param session The account's session key pair.
     * @return The change.
     */
    public static ChatRosterChange create(ChatAddress chat, ChatRosterEventType type, PeerAddress account, SigningKeyPair session)
    {
        long time = System.currentTimeMillis();
        ChatRosterChange unsigned = new ChatRosterChange(chat, type, account, time, session.publicKey(), new byte[0]);
        return new ChatRosterChange(chat, type, account, time, session.publicKey(), session.sign(unsigned.tbs()));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.CHAT_ROSTER_CHANGE).str(this.chat).str(this.type).str(this.account).integer(this.time).key(this.signer).toByteArray();
    }

    /**
     * Returns whether the change is well formed.
     *
     * @return True if it names a chat, a known type, an account that is not a host, and a time.
     */
    @Override
    public boolean isWellFormed()
    {
        return this.chat != null && this.type != null && this.type != ChatRosterEventType.UNKNOWN && this.account != null && !this.account.isHost() && this.time > 0;
    }
}
