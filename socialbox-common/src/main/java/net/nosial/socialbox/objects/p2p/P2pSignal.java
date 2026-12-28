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

package net.nosial.socialbox.objects.p2p;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.enums.p2p.P2pSignalType;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * A signal of a device to the devices of a call, signed by the device's session. A device of a call
 * is its session key, so a session description a signal carries (with its DTLS fingerprint) is bound to the device
 * that made it, and no server can swap it.
 *
 * @param scope The call's scope, {@code direct:<chat_uuid>} or a space's address.
 * @param callUuid The call.
 * @param type The signal's type.
 * @param from The sending account.
 * @param to The receiving account of a directed signal, null otherwise.
 * @param toKey The receiving device's session key of a directed signal, null otherwise.
 * @param seq The signal's number, from 1 for each session and call.
 * @param time When it was signed (ms).
 * @param payload What it carries.
 * @param signer The sending device's session key.
 * @param signature The signature.
 */
public record P2pSignal(String scope, UUID callUuid, P2pSignalType type, PeerAddress from, PeerAddress to, TypedKey toKey, long seq,
                        long time, P2pPayload payload, TypedKey signer, byte[] signature) implements SignedInterface
{
    /**
     * Creates a signed signal, made now.
     *
     * @param scope The call's scope.
     * @param callUuid The call.
     * @param type The type.
     * @param from The sending account.
     * @param to The receiving account of a directed signal, null otherwise.
     * @param toKey The receiving device's session key of a directed signal, null otherwise.
     * @param seq The signal's number for this session and call.
     * @param payload What it carries.
     * @param session The sending device's session key pair.
     * @return The signal.
     */
    public static P2pSignal create(String scope, UUID callUuid, P2pSignalType type, PeerAddress from, PeerAddress to, TypedKey toKey, long seq,
                                   P2pPayload payload, SigningKeyPair session)
    {
        long time = System.currentTimeMillis();
        P2pPayload body = payload == null ? P2pPayload.empty() : payload;
        P2pSignal unsigned = new P2pSignal(scope, callUuid, type, from, to, toKey, seq, time, body, session.publicKey(), new byte[0]);
        return new P2pSignal(scope, callUuid, type, from, to, toKey, seq, time, body, session.publicKey(), session.sign(unsigned.tbs()));
    }

    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.P2P_SIGNAL)
                .str(this.scope)
                .uuid(this.callUuid)
                .str(this.type)
                .str(this.from)
                .str(this.to)
                .key(this.toKey)
                .integer(this.seq)
                .integer(this.time)
                .lp(Cryptography.hash(this.payload == null ? new byte[0] : Capnp.encode(this.payload)))
                .key(this.signer)
                .toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        if(this.scope == null || this.scope.isEmpty() || this.scope.length() > Validate.MAX_ADDRESS_LENGTH || !Uuids.isValid(this.callUuid) ||
                this.type == null || this.from == null || this.from.isHost() || this.seq < 1 || this.payload == null ||
                !this.payload.isWellFormedFor(this.type))
        {
            return false;
        }

        return this.type.isDirected() ? this.to != null && !this.to.isHost() && this.toKey != null : this.to == null && this.toKey == null;
    }
}
