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

package net.nosial.socialbox.server.classes;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

public final class PngFrames
{
    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    /**
     * What the image holds.
     *
     * @param frames The frames (1 for a still).
     * @param duration One loop's duration in milliseconds (0 for a still).
     */
    public record Info(long frames, long duration)
    {
    }

    /**
     * Scans a PNG or APNG.
     *
     * @param input The image (read to IEND, not closed).
     * @param width The width it must have.
     * @param height The height it must have.
     * @return What it holds, or null if it is malformed or of other dimensions.
     * @throws IOException If the input cannot be read.
     */
    public static Info scan(InputStream input, long width, long height) throws IOException
    {
        DataInputStream stream = new DataInputStream(input);
        byte[] signature = stream.readNBytes(SIGNATURE.length);
        if(!Arrays.equals(signature, SIGNATURE))
        {
            return null;
        }

        boolean first = true;
        boolean imageData = false;
        long declaredFrames = -1;
        long frames = 0;
        long duration = 0;
        try
        {
            while(true)
            {
                long length = Integer.toUnsignedLong(stream.readInt());
                int type = stream.readInt();
                if(length > Integer.MAX_VALUE)
                {
                    return null;
                }

                if(first != (type == chunk("IHDR")))
                {
                    return null;
                }

                if(type == chunk("IHDR"))
                {
                    first = false;
                    if(length != 13 || Integer.toUnsignedLong(stream.readInt()) != width || Integer.toUnsignedLong(stream.readInt()) != height)
                    {
                        return null;
                    }

                    stream.skipNBytes(5);
                }
                else if(type == chunk("acTL"))
                {
                    if(length != 8 || declaredFrames >= 0 || imageData)
                    {
                        return null;
                    }

                    declaredFrames = Integer.toUnsignedLong(stream.readInt());
                    stream.skipNBytes(4); // plays
                    if(declaredFrames < 1)
                    {
                        return null;
                    }
                }
                else if(type == chunk("fcTL"))
                {
                    if(length != 26 || declaredFrames < 0)
                    {
                        return null;
                    }

                    stream.skipNBytes(4); // sequence number
                    long frameWidth = Integer.toUnsignedLong(stream.readInt());
                    long frameHeight = Integer.toUnsignedLong(stream.readInt());
                    long x = Integer.toUnsignedLong(stream.readInt());
                    long y = Integer.toUnsignedLong(stream.readInt());
                    int delayNumerator = stream.readUnsignedShort();
                    int delayDenominator = stream.readUnsignedShort();
                    stream.skipNBytes(2); // dispose and blend
                    if(frameWidth != width || frameHeight != height || x != 0 || y != 0 || ++frames > declaredFrames)
                    {
                        return null;
                    }

                    duration += delayNumerator * 1000L / (delayDenominator == 0 ? 100 : delayDenominator);
                }
                else if(type == chunk("IDAT") || type == chunk("fdAT"))
                {
                    imageData = true;
                    stream.skipNBytes(length);
                }
                else if(type == chunk("IEND"))
                {
                    if(length != 0 || !imageData)
                    {
                        return null;
                    }

                    stream.skipNBytes(4); // CRC
                    break;
                }
                else
                {
                    stream.skipNBytes(length);
                }

                stream.skipNBytes(4); // CRC
            }
        }
        catch(EOFException e)
        {
            return null;
        }

        if(declaredFrames < 0)
        {
            return new Info(1, 0);
        }

        return frames == declaredFrames ? new Info(frames, duration) : null;
    }

    /**
     * Converts a four-character chunk type identifier into its 32-bit integer representation.
     *
     * @param type The four-character chunk type identifier.
     * @return The integer value formed from the first four characters of the chunk type.
     */
    private static int chunk(String type)
    {
        return (type.charAt(0) << 24) | (type.charAt(1) << 16) | (type.charAt(2) << 8) | type.charAt(3);
    }
}
