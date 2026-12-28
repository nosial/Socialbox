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
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.enums.p2p.P2pEnvelopeType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * A signal as servers carry it. A broadcast signal is sealed under the scope's key of an epoch, or,
 * in a public scope, travels in the clear in {@code signal}. A directed signal is sealed under a message key that
 * {@code seal} wraps to the receiving device's call key.
 *
 * @param scope The call's scope.
 * @param callUuid The call.
 * @param type What servers see of the signal's type.
 * @param sender The sending account, set by the server in direct and public scopes.
 * @param route The receiving session at a group call's origin, for a directed signal of a group call.
 * @param toKey The receiving device's session key, for a directed signal.
 * @param epoch The epoch of the scope's key a broadcast signal is sealed under.
 * @param seal The message key sealed to the receiving device's call key, for a directed signal.
 * @param sealed The sealed signal.
 * @param signal The signal in the clear, for a broadcast signal of a public scope.
 * @param position The envelope's position in its mailbox, set by the server.
 * @param time When the server took it (ms), set by the server.
 */
public record P2pEnvelope(String scope, UUID callUuid, P2pEnvelopeType type, PeerAddress sender, UUID route, TypedKey toKey, long epoch,
                          SealedKey seal, byte[] sealed, P2pSignal signal, long position, long time)
{
    /**
     * Returns the envelope as a server keeps it, with the sender, position and time it set.
     *
     * @param sender The sending account, null in a private scope.
     * @param position The position.
     * @param time When the server took it.
     * @return The envelope.
     */
    public P2pEnvelope stamped(PeerAddress sender, long position, long time)
    {
        return new P2pEnvelope(this.scope, this.callUuid, this.type, sender, this.route, this.toKey, this.epoch, this.seal, this.sealed, this.signal,
                position, time);
    }

    /**
     * Returns whether the envelope is directed, to one device.
     *
     * @return True if it names a receiving device.
     */
    public boolean isDirected()
    {
        return this.toKey != null;
    }

    /**
     * Returns the envelope's size as it counts against {@code p2p_max_signal}, the bytes of what it carries.
     *
     * @return The size.
     */
    public int size()
    {
        int size = this.sealed == null ? 0 : this.sealed.length;
        if(this.seal != null)
        {
            size += (this.seal.encapsulation() == null ? 0 : this.seal.encapsulation().length) + (this.seal.wrappedKey() == null ? 0 : this.seal.wrappedKey().length);
        }

        if(this.signal != null)
        {
            size += Capnp.encode(this.signal).length;
        }

        return size;
    }

    /**
     * Returns whether the envelope has one well-formed shape. A directed envelope is sealed with a seal and names no
     * clear signal, a sealed broadcast envelope names no device, and a clear broadcast envelope carries only its
     * signal, which matches the envelope's scope, call and type.
     *
     * @param maxSize The largest size ({@code p2p_max_signal}).
     * @return True if well formed.
     */
    public boolean isWellFormed(int maxSize)
    {
        if(this.scope == null || this.scope.isEmpty() || this.scope.length() > Validate.MAX_ADDRESS_LENGTH || !Uuids.isValid(this.callUuid) ||
                this.type == null || this.type == P2pEnvelopeType.UNKNOWN || this.epoch < 0 || (this.route != null && !Uuids.isValid(this.route)) ||
                this.size() > maxSize)
        {
            return false;
        }

        if(this.isDirected())
        {
            return this.type == P2pEnvelopeType.SIGNAL && this.seal != null && this.sealed != null && this.sealed.length > 0 && this.signal == null;
        }

        if(this.signal != null)
        {
            return this.sealed == null && this.seal == null && this.route == null && this.scope.equals(this.signal.scope()) &&
                    this.callUuid.equals(this.signal.callUuid()) && this.signal.type() != null && !this.signal.type().isDirected() &&
                    this.signal.type().envelopeType() == this.type;
        }

        return this.seal == null && this.route == null && this.sealed != null && this.sealed.length > 0;
    }
}
