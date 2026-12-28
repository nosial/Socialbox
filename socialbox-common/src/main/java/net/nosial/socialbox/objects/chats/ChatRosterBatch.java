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
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * The roster changes of a public group chat gathered over a short window, telling who joined or
 * left the roster by themselves, which is not part of the signed log. The origin signs each batch once with its host
 * key, at the one change position it takes in the chat's change stream, so a busy chat costs one signature and one
 * position per window however many join or leave. The signed form is shown below.
 * <pre>
 *     chat-roster(a host key of the chat's domain) = {chat: str, modseq: int, time: int,
 *                                                     changes: int(count) || [lp(hash of each member-signed change)]}
 * </pre>
 * Readers check the signer against the chat domain's trusted host keys, so only the origin speaks for its roster and
 * nobody else (another server, a member) can make one up; the origin can still leave changes out, as it can refuse
 * anyone its roster.
 *
 * @param chat The chat.
 * @param modseq The batch's change position.
 * @param time When the origin signed it (ms).
 * @param changes The changes, oldest first; at most {@link #MAX_CHANGES}.
 * @param signer The origin's host key.
 * @param signature The signature.
 */
public record ChatRosterBatch(ChatAddress chat, long modseq, long time, List<ChatRosterChange> changes, TypedKey signer, byte[] signature) implements SignedInterface
{
    public static final int MAX_CHANGES = 1000;
    public static final long MAX_WINDOW = 60_000L;

    /**
     * Normalizes the list.
     */
    public ChatRosterBatch
    {
        changes = changes == null ? List.of() : List.copyOf(changes);
    }

    /**
     * Creates a signed batch.
     *
     * @param chat The chat.
     * @param modseq The change position.
     * @param changes The changes, oldest first.
     * @param host The origin's host key pair.
     * @return The batch.
     */
    public static ChatRosterBatch create(ChatAddress chat, long modseq, List<ChatRosterChange> changes, SigningKeyPair host)
    {
        long time = System.currentTimeMillis();
        ChatRosterBatch unsigned = new ChatRosterBatch(chat, modseq, time, changes, host.publicKey(), new byte[0]);
        return new ChatRosterBatch(chat, modseq, time, changes, host.publicKey(), host.sign(unsigned.tbs()));
    }

    @Override
    public byte[] tbs()
    {
        LpWriter writer = LpWriter.label(DomainLabel.CHAT_ROSTER)
                .str(this.chat)
                .integer(this.modseq)
                .integer(this.time)
                .integer(this.changes.size());
        for(ChatRosterChange change : this.changes)
        {
            writer.lp(change == null ? null : change.hash());
        }

        return writer.key(this.signer).toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        return this.chat != null && !this.chat.isPrivate() && this.modseq > 0 && this.time > 0 && !this.changes.isEmpty() &&
                this.changes.size() <= MAX_CHANGES && this.changes.stream().allMatch(change -> change != null && change.isWellFormed() &&
                this.chat.equals(change.chat()));
    }
}
