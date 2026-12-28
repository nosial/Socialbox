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

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.interfaces.CodedEnumInterface;

import java.nio.ByteBuffer;
import java.util.UUID;

public record EnvelopeHeader(String version, EnvelopeType type, UUID sessionUuid, long seq, long time)
{
    public static final int SIZE = 35;
    public static final long MAX_SEQ = Long.MAX_VALUE;

    /**
     * Creates a header for the current time and protocol version.
     *
     * @param type The envelope type.
     * @param sessionUuid The session identifier.
     * @param seq The sequence number.
     * @return The header.
     */
    public static EnvelopeHeader now(EnvelopeType type, UUID sessionUuid, long seq)
    {
        return new EnvelopeHeader(Protocol.VERSION, type, sessionUuid, seq, System.currentTimeMillis());
    }

    /**
     * Encodes the header.
     *
     * @return The 43 header bytes.
     * @throws SocialboxException If the version is not a valid "major.minor" version.
     */
    public byte[] encode()
    {
        int[] version = Protocol.parseVersion(this.version);
        ByteBuffer buffer = ByteBuffer.allocate(SIZE);
        buffer.put((byte) version[0]);
        buffer.put((byte) version[1]);
        buffer.put((byte) this.type.getCode());
        buffer.putLong(this.sessionUuid.getMostSignificantBits());
        buffer.putLong(this.sessionUuid.getLeastSignificantBits());
        buffer.putLong(this.seq);
        buffer.putLong(this.time);
        return buffer.array();
    }

    /**
     * Decodes a header from the start of an envelope.
     *
     * @param envelope The envelope bytes.
     * @return The header.
     * @throws SocialboxException If the header is malformed.
     */
    public static EnvelopeHeader decode(byte[] envelope)
    {
        if(envelope == null || envelope.length < SIZE)
        {
            throw new IllegalArgumentException("Envelope is too short");
        }

        ByteBuffer buffer = ByteBuffer.wrap(envelope, 0, SIZE);
        String version = (buffer.get() & 0xFF) + "." + (buffer.get() & 0xFF);
        EnvelopeType type = CodedEnumInterface.fromCode(EnvelopeType.class, buffer.get() & 0xFF);
        if(type == null)
        {
            throw new IllegalArgumentException("Unknown envelope type");
        }

        UUID sessionUuid = new UUID(buffer.getLong(), buffer.getLong());
        return new EnvelopeHeader(version, type, sessionUuid, buffer.getLong(), buffer.getLong());
    }

    /**
     * Returns whether the envelope's time is within a clock skew of a time both sides refuse
     * envelopes outside it.
     *
     * @param now The time to compare with, in milliseconds.
     * @param maxClockSkew The largest difference allowed, in milliseconds.
     * @return True if the envelope is current.
     */
    public boolean isFresh(long now, long maxClockSkew)
    {
        return Math.abs(now - this.time) <= maxClockSkew;
    }
}
