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

package net.nosial.socialbox.enums.p2p;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum P2pSignalType implements NamedEnumInterface
{
    /**
     * A value this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Starts a call in a direct chat.
     */
    RING,

    /**
     * Answers a ring from this device. The first accept wins.
     */
    ACCEPT,

    /**
     * Refuses a ring.
     */
    DECLINE,

    /**
     * Refuses a ring because the device is in another call.
     */
    BUSY,

    /**
     * Withdraws a ring nobody answered.
     */
    CANCEL,

    /**
     * Joins a group call, or starts one when it carries settings.
     */
    JOIN,

    /**
     * Keeps a device in a group call.
     */
    HEARTBEAT,

    /**
     * Leaves a group call.
     */
    LEAVE,

    /**
     * Ends a direct call.
     */
    HANGUP,

    /**
     * The device's own microphone, camera and screen state.
     */
    MEDIA,

    /**
     * Changes a group call's settings.
     */
    SETTINGS,

    /**
     * Moderates a group call's participant.
     */
    CONTROL,

    /**
     * A WebRTC offer, to one device.
     */
    OFFER,

    /**
     * A WebRTC answer, to one device.
     */
    ANSWER,

    /**
     * A new WebRTC session description, to one device.
     */
    RENEGOTIATE,

    /**
     * ICE candidates, to one device. An empty list ends them.
     */
    CANDIDATE,

    /**
     * The sender's SFrame key, to one device.
     */
    KEY,

    /**
     * Asks for, accepts or refuses a forwarded stream, to one device.
     */
    FORWARD;

    /**
     * Returns whether signals of this type go to one device, sealed to its call key, rather than to the scope.
     *
     * @return True for a directed type.
     */
    public boolean isDirected()
    {
        return switch(this)
        {
            case OFFER, ANSWER, RENEGOTIATE, CANDIDATE, KEY, FORWARD -> true;
            default -> false;
        };
    }

    /**
     * Returns what servers see of this type in an envelope.
     *
     * @return The envelope type.
     */
    public P2pEnvelopeType envelopeType()
    {
        return switch(this)
        {
            case RING -> P2pEnvelopeType.RING;
            case JOIN -> P2pEnvelopeType.JOIN;
            case HEARTBEAT -> P2pEnvelopeType.HEARTBEAT;
            case LEAVE -> P2pEnvelopeType.LEAVE;
            case SETTINGS -> P2pEnvelopeType.SETTINGS;
            case CONTROL -> P2pEnvelopeType.CONTROL;
            default -> P2pEnvelopeType.SIGNAL;
        };
    }
}
