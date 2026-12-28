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

package net.nosial.socialbox.classes.encoding;

import net.nosial.socialbox.exceptions.SocialboxException;
import org.msgpack.core.MessageFormat;
import org.msgpack.core.MessagePack;
import org.msgpack.core.MessagePackException;
import org.msgpack.core.MessageUnpacker;
import org.msgpack.value.ValueType;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

public final class MsgpackValidator
{
    static
    {
        System.setProperty("msgpack.universal-buffer", "true");
    }

    public static final int MAX_DEPTH = 32;
    public static final int MAX_ELEMENTS = 262_144;
    private static final BigInteger MAX_INTEGER = BigInteger.valueOf(Long.MAX_VALUE);

    private MsgpackValidator()
    {
    }

    /**
     * Validates MessagePack data.
     *
     * @param data The data.
     * @throws SocialboxException If the data breaks one of the rules.
     */
    public static void validate(byte[] data)
    {
        try(MessageUnpacker unpacker = MessagePack.newDefaultUnpacker(data))
        {
            if(!unpacker.hasNext())
            {
                throw new IllegalArgumentException("Empty MessagePack value");
            }

            int[] elements = {0};
            value(unpacker, data.length, 0, elements);
            if(unpacker.hasNext())
            {
                throw new IllegalArgumentException("Trailing bytes after the MessagePack value");
            }
        }
        catch(IOException | MessagePackException e)
        {
            throw new IllegalArgumentException("Malformed MessagePack value", e);
        }
    }

    /**
     * Validates one value.
     *
     * @param unpacker The unpacker.
     * @param size The size of the data.
     * @param depth The nesting depth of the value.
     * @param elements The number of values read so far, counted up.
     * @throws IOException If reading fails.
     */
    private static void value(MessageUnpacker unpacker, int size, int depth, int[] elements) throws IOException
    {
        if(++elements[0] > MAX_ELEMENTS)
        {
            throw new IllegalArgumentException("Too many MessagePack values");
        }

        MessageFormat format = unpacker.getNextFormat();
        switch(format.getValueType())
        {
            case NIL, BOOLEAN, FLOAT -> unpacker.skipValue();
            case INTEGER ->
            {
                if(format != MessageFormat.UINT64)
                {
                    unpacker.skipValue();
                }
                else if(unpacker.unpackBigInteger().compareTo(MAX_INTEGER) > 0)
                {
                    throw new IllegalArgumentException("Integer out of range");
                }
            }
            case STRING -> string(unpacker, size);
            case BINARY ->
            {
                int length = unpacker.unpackBinaryHeader();
                requireAvailable(unpacker, size, length);
                unpacker.readPayload(length);
            }
            case ARRAY ->
            {
                int count = unpacker.unpackArrayHeader();
                requireAvailable(unpacker, size, count);
                requireDepth(depth + 1);
                for(int i = 0; i < count; i++)
                {
                    value(unpacker, size, depth + 1, elements);
                }
            }
            case MAP ->
            {
                int count = unpacker.unpackMapHeader();
                requireAvailable(unpacker, size, (long) count * 2);
                requireDepth(depth + 1);
                Set<String> keys = new HashSet<>();
                for(int i = 0; i < count; i++)
                {
                    if(unpacker.getNextFormat().getValueType() != ValueType.STRING)
                    {
                        throw new IllegalArgumentException("Map keys must be strings");
                    }

                    if(!keys.add(string(unpacker, size)))
                    {
                        throw new IllegalArgumentException("Duplicate map key");
                    }

                    value(unpacker, size, depth + 1, elements);
                }
            }
            case EXTENSION -> throw new IllegalArgumentException("MessagePack extension types are not allowed");
        }
    }

    /**
     * Reads and validates a string.
     *
     * @param unpacker The unpacker.
     * @param size The size of the data.
     * @return The string.
     * @throws IOException If reading fails.
     */
    private static String string(MessageUnpacker unpacker, int size) throws IOException
    {
        int length = unpacker.unpackRawStringHeader();
        requireAvailable(unpacker, size, length);
        byte[] bytes = unpacker.readPayload(length);
        try
        {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        }
        catch(CharacterCodingException e)
        {
            throw new IllegalArgumentException("Strings must be valid UTF-8");
        }
    }

    /**
     * Rejects a length header claiming more bytes (or, for arrays and maps, more entries) than remain.
     *
     * @param unpacker The unpacker.
     * @param size The size of the data.
     * @param length The claimed length.
     */
    private static void requireAvailable(MessageUnpacker unpacker, int size, long length)
    {
        if(length < 0 || length > size - unpacker.getTotalReadBytes())
        {
            throw new IllegalArgumentException("MessagePack length exceeds the data");
        }
    }

    /**
     * Rejects nesting deeper than {@value #MAX_DEPTH}.
     *
     * @param depth The depth.
     */
    private static void requireDepth(int depth)
    {
        if(depth > MAX_DEPTH)
        {
            throw new IllegalArgumentException("MessagePack value nested too deeply");
        }
    }
}