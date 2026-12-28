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

import org.capnproto.AnyPointer;
import org.capnproto.SegmentReader;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

public final class Capabilities
{
    private static final long OTHER = 3;
    private static final int BYTES_PER_WORD = 8;
    private static final VarHandle SEGMENT;
    private static final VarHandle POINTER;

    static
    {
        try
        {
            Class<?> type = AnyPointer.Builder.class;
            MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(type, MethodHandles.lookup());
            SEGMENT = lookup.findVarHandle(type, "segment", Class.forName("org.capnproto.SegmentBuilder"));
            POINTER = lookup.findVarHandle(type, "pointer", int.class);
        }
        catch(ReflectiveOperationException e)
        {
            throw new ExceptionInInitializerError(e);
        }
    }

    /**
     * Points a pointer at an entry of the payload's capability table.
     *
     * @param pointer The pointer.
     * @param index The capability table index.
     */
    public static void set(AnyPointer.Builder pointer, int index)
    {
        if(!pointer.isNull())
        {
            pointer.clear();
        }

        SegmentReader segment = (SegmentReader) SEGMENT.get(pointer);
        segment.buffer.putLong((int) POINTER.get(pointer) * BYTES_PER_WORD, ((long) index << 32) | OTHER);
    }
}
