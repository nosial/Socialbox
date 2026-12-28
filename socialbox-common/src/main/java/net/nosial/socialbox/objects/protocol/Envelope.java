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

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * An opened envelope. Only its session key authenticates it, so it proves nothing to anyone but the two ends.
 *
 * @param header The header.
 * @param body The body.
 */
public record Envelope(EnvelopeHeader header, byte[] body)
{
    /**
     * Seals an envelope.
     *
     * @param header The header, which becomes the AEAD additional data.
     * @param key The direction's key for the header's sequence number ({@link TransportKey#at(long)}).
     * @param body The body.
     * @return The sealed envelope.
     */
    public static SealedEnvelope seal(EnvelopeHeader header, byte[] key, byte[] body)
    {
        byte[] content = body == null ? new byte[0] : body;
        byte[] payload = new byte[paddedLength(4 + content.length) + Cryptography.SEAL_OVERHEAD];
        ByteBuffer.wrap(payload, Cryptography.NONCE_LENGTH, 4 + content.length).putInt(content.length).put(content);
        return new SealedEnvelope(header, Cryptography.sealInPlace(key, payload, header.encode()));
    }

    /**
     * Returns the Padmé length of a plaintext. With {@code E = floor(log2 L)} and {@code S = floor(log2 E) + 1}, the
     * last {@code E - S} bits are rounded up to zero, which costs at most 12 % and hides the exact size.
     *
     * @param length The length, at least 4.
     * @return The padded length.
     */
    static int paddedLength(int length)
    {
        int exponent = 31 - Integer.numberOfLeadingZeros(length);
        int mask = (1 << (exponent - (32 - Integer.numberOfLeadingZeros(exponent)))) - 1;
        return (length + mask) & ~mask;
    }

    /**
     * Removes the padding, refusing any plaintext the sender would not have produced.
     *
     * @param padded The padded plaintext.
     * @return The content.
     * @throws IllegalArgumentException If the padding is malformed.
     */
    private static byte[] unpad(byte[] padded)
    {
        int length = padded.length < 4 ? -1 : ByteBuffer.wrap(padded).getInt();
        if(length < 0 || length > padded.length - 4 || paddedLength(4 + length) != padded.length)
        {
            throw new IllegalArgumentException("Malformed envelope padding");
        }

        for(int i = 4 + length; i < padded.length; i++)
        {
            if(padded[i] != 0)
            {
                throw new IllegalArgumentException("Malformed envelope padding");
            }
        }

        return Arrays.copyOfRange(padded, 4, 4 + length);
    }

    /**
     * Opens an envelope, authenticating its header with the payload. A header rebuilt from HTTP headers authenticates
     * exactly like one read from a frame, because both encode to the same bytes.
     *
     * @param envelope The sealed envelope.
     * @param key The direction's key for the header's sequence number.
     * @return The opened envelope.
     * @throws SocialboxException If the envelope does not authenticate.
     * @throws IllegalArgumentException If the envelope is malformed.
     */
    public static Envelope open(SealedEnvelope envelope, byte[] key)
    {
        return new Envelope(envelope.header(), unpad(Cryptography.unseal(key, envelope.payload(), envelope.header().encode())));
    }
}
