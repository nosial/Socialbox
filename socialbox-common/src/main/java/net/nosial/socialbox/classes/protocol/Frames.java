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

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.enums.FrameType;
import net.nosial.socialbox.interfaces.CodedEnumInterface;

import java.util.Arrays;

public final class Frames
{
    private static final int MAX_PAYLOAD = ProtocolConstant.MAX_FRAME_SIZE.getInt();

    /**
     * Builds a frame.
     *
     * @param type The frame type.
     * @param payload The payload, may be null.
     * @return The frame bytes.
     * @throws SocialboxException If the payload exceeds the protocol's largest {@code max_frame_size}; each side
     *                            enforces its own, smaller limit when it reads.
     */
    public static byte[] build(FrameType type, byte[] payload)
    {
        byte[] data = payload == null ? new byte[0] : payload;
        if(data.length > MAX_PAYLOAD)
        {
            throw new IllegalArgumentException("The frame payload is too large");
        }

        byte[] frame = new byte[data.length + 1];
        frame[0] = (byte) type.getCode();
        System.arraycopy(data, 0, frame, 1, data.length);
        return frame;
    }

    /**
     * Returns the payload of a frame.
     *
     * @param frame The frame bytes.
     * @return The payload.
     */
    public static byte[] payload(byte[] frame)
    {
        return Arrays.copyOfRange(frame, 1, frame.length);
    }

    /**
     * Returns the type of a frame.
     *
     * @param frame The frame bytes.
     * @return The frame type.
     * @throws SocialboxException If the frame is empty, too large or of an unknown type.
     */
    public static FrameType type(byte[] frame)
    {
        if(frame == null || frame.length == 0 || frame.length > MAX_PAYLOAD + 1)
        {
            throw new IllegalArgumentException("Invalid frame size");
        }

        FrameType type = CodedEnumInterface.fromCode(FrameType.class, frame[0] & 0xFF);
        if(type == null)
        {
            throw new IllegalArgumentException(String.format("Unknown frame type 0x%02x", frame[0] & 0xFF));
        }

        return type;
    }
}
