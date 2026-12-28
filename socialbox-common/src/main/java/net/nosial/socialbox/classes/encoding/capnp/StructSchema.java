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

import org.capnproto.StructList;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class StructSchema
{
    private final long id;
    private final String name;
    private final int dataWords;
    private final int pointerCount;
    private final int discriminantOffset;
    private final CapnpStruct.Factory factory;
    private final StructList.Factory<CapnpStruct.Builder, CapnpStruct.Reader> listFactory;
    private Map<String, FieldSchema> fields = Map.of();

    /**
     * Creates a struct schema without fields; the loader adds them once every struct of the schema exists.
     *
     * @param id The node id.
     * @param name The display name, {@code file:Path}.
     * @param dataWords The size of the data section in words.
     * @param pointerCount The number of pointers.
     * @param discriminantOffset The offset of the union's discriminant in 16-bit units, or -1 without a union.
     */
    StructSchema(long id, String name, int dataWords, int pointerCount, int discriminantOffset)
    {
        this.id = id;
        this.name = name;
        this.dataWords = dataWords;
        this.pointerCount = pointerCount;
        this.discriminantOffset = discriminantOffset;
        this.factory = new CapnpStruct.Factory(this);
        this.listFactory = new StructList.Factory<>(this.factory);
    }

    /**
     * Sets the fields, once, while the schema loads.
     *
     * @param fields The fields, in ordinal order.
     */
    void setFields(List<FieldSchema> fields)
    {
        Map<String, FieldSchema> byName = new LinkedHashMap<>();
        for(FieldSchema field : fields)
        {
            byName.put(field.name(), field);
        }

        this.fields = Collections.unmodifiableMap(byName);
    }

    /**
     * Returns the node id.
     *
     * @return The id.
     */
    public long id()
    {
        return this.id;
    }

    /**
     * Returns the display name, {@code file:Path}.
     *
     * @return The name.
     */
    public String name()
    {
        return this.name;
    }

    /**
     * Returns the size of the data section.
     *
     * @return The size in words.
     */
    public int dataWords()
    {
        return this.dataWords;
    }

    /**
     * Returns the number of pointers.
     *
     * @return The pointer count.
     */
    public int pointerCount()
    {
        return this.pointerCount;
    }

    /**
     * Returns the offset of the union's discriminant.
     *
     * @return The offset in 16-bit units, or -1 if the struct has no union.
     */
    public int discriminantOffset()
    {
        return this.discriminantOffset;
    }

    /**
     * Returns the fields by name, in ordinal order.
     *
     * @return The fields.
     */
    public Map<String, FieldSchema> fields()
    {
        return this.fields;
    }

    /**
     * Returns a field.
     *
     * @param name The field name.
     * @return The field.
     * @throws IllegalArgumentException If the struct has no such field.
     */
    public FieldSchema field(String name)
    {
        FieldSchema field = this.fields.get(name);
        if(field == null)
        {
            throw new IllegalArgumentException(this.name + " has no field '" + name + "'");
        }

        return field;
    }

    /**
     * Returns the factory of the struct's readers and builders.
     *
     * @return The factory.
     */
    public CapnpStruct.Factory factory()
    {
        return this.factory;
    }

    /**
     * Returns the factory of lists of the struct.
     *
     * @return The list factory.
     */
    public StructList.Factory<CapnpStruct.Builder, CapnpStruct.Reader> listFactory()
    {
        return this.listFactory;
    }

    @Override
    public String toString()
    {
        return this.name;
    }
}
