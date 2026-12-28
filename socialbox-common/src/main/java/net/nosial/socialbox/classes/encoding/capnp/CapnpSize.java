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

package net.nosial.socialbox.classes.encoding.capnp;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public final class CapnpSize
{
    public static final long UNKNOWN = -1;
    private static final int MAX_DEPTH = 64;
    private static final long OVERHEAD = 48;
    private static final long SCALAR = 16;
    private static final long RESULTS = 24;

    // Record accessors, or null for a record that cannot be read through public accessors
    private static final ClassValue<MethodHandle[]> ACCESSORS = new ClassValue<>()
    {
        @Override
        protected MethodHandle[] computeValue(Class<?> type)
        {
            RecordComponent[] components = type.getRecordComponents();
            MethodHandle[] handles = new MethodHandle[components.length];
            try
            {
                for(int i = 0; i < components.length; i++)
                {
                    handles[i] = MethodHandles.publicLookup().unreflect(components[i].getAccessor());
                }
            }
            catch(ReflectiveOperationException | RuntimeException e)
            {
                return null;
            }

            return handles;
        }
    };

    // Whether a type travels as its text (a public static parse(String), as CapnpConverters reads it back)
    private static final ClassValue<Boolean> TEXTUAL = new ClassValue<>()
    {
        @Override
        protected Boolean computeValue(Class<?> type)
        {
            return CapnpConverters.parser(type) != null;
        }
    };

    /**
     * Estimates a value's written size.
     *
     * @param value The value, such as a method's result.
     * @return The estimate in bytes, at least the real size, or {@link #UNKNOWN}.
     */
    public static long estimate(Object value)
    {
        long size = estimate(value, 0);
        return size < 0 ? UNKNOWN : RESULTS + size;
    }

    /**
     * Estimates a value's written size, recursively traversing supported container and record values up to the maximum
     * allowed depth.
     *
     * @param value The value to estimate.
     * @param depth The current traversal depth.
     * @return The estimated size in bytes, or {@link #UNKNOWN} if the value cannot be estimated or the maximum depth is
     * exceeded.
     */
    private static long estimate(Object value, int depth)
    {
        if(depth > MAX_DEPTH)
        {
            return UNKNOWN;
        }

        return switch(value)
        {
            case null -> 8;
            case Boolean ignored -> SCALAR;
            case Number ignored -> SCALAR;
            case Character ignored -> SCALAR;
            case byte[] bytes -> OVERHEAD + words(bytes.length);
            case CharSequence text -> OVERHEAD + words(3L * text.length() + 1);
            case UUID ignored -> OVERHEAD;
            case NamedEnumInterface named -> OVERHEAD + words(3L * named.getName().length() + 1);
            case Enum<?> constant -> OVERHEAD + words(3L * constant.name().length() + 1);
            case Collection<?> items -> sum(items, depth);
            case Object[] items -> sum(Arrays.asList(items), depth);
            case Map<?, ?> entries -> map(entries, depth);
            case Record record -> record(record, depth);
            default -> TEXTUAL.get(value.getClass()) ? OVERHEAD + words(3L * value.toString().length() + 1) : UNKNOWN;
        };
    }

    /**
     * Estimates the written size of a collection and its elements.
     *
     * @param items The collection to estimate.
     * @param depth The current traversal depth.
     * @return The estimated size in bytes, or {@link #UNKNOWN} if an element size cannot be estimated.
     */
    private static long sum(Collection<?> items, int depth)
    {
        long total = OVERHEAD;
        for(Object item : items)
        {
            long size = estimate(item, depth + 1);
            if(size < 0)
            {
                return UNKNOWN;
            }

            total += OVERHEAD + size;
        }

        return total;
    }

    /**
     * Estimates the written size of a map, including each key and value.
     *
     * @param entries The map to estimate.
     * @param depth The current traversal depth.
     * @return The estimated size in bytes, or {@link #UNKNOWN} if a key or value size cannot be estimated.
     */
    private static long map(Map<?, ?> entries, int depth)
    {
        long total = OVERHEAD;
        for(Map.Entry<?, ?> entry : entries.entrySet())
        {
            long key = estimate(entry.getKey(), depth + 1);
            long value = estimate(entry.getValue(), depth + 1);
            if(key < 0 || value < 0)
            {
                return UNKNOWN;
            }

            total += OVERHEAD + key + value;
        }

        return total;
    }

    /**
     * Estimates the written size of a record and its component values.
     *
     * @param record The record to estimate.
     * @param depth The current traversal depth.
     * @return The estimated size in bytes, or {@link #UNKNOWN} if the record accessors are unavailable, a component cannot
     * be read, or a component size cannot be estimated.
     */
    private static long record(Record record, int depth)
    {
        MethodHandle[] accessors = ACCESSORS.get(record.getClass());
        if(accessors == null)
        {
            return UNKNOWN;
        }

        long total = OVERHEAD;
        for(MethodHandle accessor : accessors)
        {
            Object component;
            try
            {
                component = accessor.invoke(record);
            }
            catch(Throwable e)
            {
                return UNKNOWN;
            }

            long size = estimate(component, depth + 1);
            if(size < 0)
            {
                return UNKNOWN;
            }

            // A plain value field writes a record as a map of its field names, so each field is counted as an entry
            total += OVERHEAD + size;
        }

        return total;
    }

    /**
     * Rounds a byte count up to the nearest Cap'n Proto word boundary.
     *
     * @param bytes The byte count to align.
     * @return The byte count rounded up to a multiple of 8.
     */
    private static long words(long bytes)
    {
        return (bytes + 7) & ~7L;
    }
}
