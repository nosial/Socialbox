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
import net.nosial.socialbox.classes.cryptography.Cryptography;

import java.util.Arrays;

/**
 * An envelope as it travels: the plain header, which is also the AEAD additional data, and the sealed payload
 * ({@code nonce || AEAD(lp(body) || lp(signature))}). Streaming transports carry both as one byte string
 * ({@link #toBytes()}); HTTP carries the header as {@code Socialbox-*} headers and the payload as the body.
 *
 * @param header The header.
 * @param payload The nonce followed by the ciphertext.
 */
public record SealedEnvelope(EnvelopeHeader header, byte[] payload)
{
    /**
     * The smallest payload: a nonce and an authentication tag.
     */
    public static final int MIN_PAYLOAD_SIZE = Cryptography.SEAL_OVERHEAD;

    /**
     * Validates the parts.
     *
     * @throws SocialboxException If a part is missing or the payload is too short.
     */
    public SealedEnvelope
    {
        if(header == null || payload == null || payload.length < MIN_PAYLOAD_SIZE)
        {
            throw new IllegalArgumentException("Envelope is too short");
        }
    }

    /**
     * Parses the byte string form: the encoded header followed by the payload.
     *
     * @param envelope The envelope bytes.
     * @return The envelope.
     * @throws SocialboxException If the envelope is malformed.
     */
    public static SealedEnvelope fromBytes(byte[] envelope)
    {
        EnvelopeHeader header = EnvelopeHeader.decode(envelope);
        return new SealedEnvelope(header, Arrays.copyOfRange(envelope, EnvelopeHeader.SIZE, envelope.length));
    }

    /**
     * Returns the byte string form: the encoded header followed by the payload.
     *
     * @return The envelope bytes.
     */
    public byte[] toBytes()
    {
        return Cryptography.concat(this.header.encode(), this.payload);
    }
}
