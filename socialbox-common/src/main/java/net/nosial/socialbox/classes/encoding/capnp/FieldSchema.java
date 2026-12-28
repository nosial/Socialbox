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

import org.capnproto.DataList;
import org.capnproto.ListFactory;
import org.capnproto.PrimitiveList;
import org.capnproto.TextList;

public final class FieldSchema
{
    private final StructSchema owner;
    private final String name;
    private final TypeSchema type;
    private final int offset;
    private final long defaultBits;
    private final int discriminant;
    private final StructSchema struct;
    private final EnumSchema enumSchema;
    private final ListFactory<?, ?> listFactory;

    /**
     * Creates a field.
     *
     * @param owner The struct or group the field belongs to.
     * @param name The field name.
     * @param type The field's type; a group is {@link CapnpType#GROUP} with the group's id.
     * @param offset The offset in units of the field's size (bits for Bool, pointers for pointer fields).
     * @param defaultBits The default value's bits, which values are stored XOR'd with.
     * @param discriminant The field's discriminant in its union, or -1 if it is not in a union.
     * @param struct The struct of a struct field or of a list of structs, or the group of a group field.
     * @param enumSchema The enum of an enum field or of a list of enums.
     */
    FieldSchema(StructSchema owner, String name, TypeSchema type, int offset, long defaultBits, int discriminant, StructSchema struct, EnumSchema enumSchema)
    {
        this.owner = owner;
        this.name = name;
        this.type = type;
        this.offset = offset;
        this.defaultBits = defaultBits;
        this.discriminant = discriminant;
        this.struct = struct;
        this.enumSchema = enumSchema;
        this.listFactory = type.type() == CapnpType.LIST ? listFactory(type.element().type(), struct) : null;
    }

    /**
     * Creates a field of the upstream {@code schema.capnp}, which the loader reads before any schema exists.
     *
     * @param name The field name.
     * @param type The field's type.
     * @param offset The offset in units of the field's size.
     * @param defaultBits The default value's bits.
     * @param struct The struct of a struct field or of a list of structs.
     * @return The field.
     */
    static FieldSchema bootstrap(String name, CapnpType type, int offset, long defaultBits, StructSchema struct)
    {
        TypeSchema element = type == CapnpType.LIST ? new TypeSchema(CapnpType.STRUCT, null, 0) : null;
        return new FieldSchema(null, name, new TypeSchema(type, element, 0), offset, defaultBits, -1, struct, null);
    }

    /**
     * Returns the struct or group the field belongs to.
     *
     * @return The owner.
     */
    public StructSchema owner()
    {
        return this.owner;
    }

    /**
     * Returns the field name.
     *
     * @return The name.
     */
    public String name()
    {
        return this.name;
    }

    /**
     * Returns the field's type.
     *
     * @return The type.
     */
    public CapnpType type()
    {
        return this.type.type();
    }

    /**
     * Returns the field's full type, with a list's element type.
     *
     * @return The type schema.
     */
    public TypeSchema typeSchema()
    {
        return this.type;
    }

    /**
     * Returns the element type of a list field.
     *
     * @return The element type, or null if the field is not a list.
     */
    public CapnpType elementType()
    {
        return this.type.element() == null ? null : this.type.element().type();
    }

    /**
     * Returns the field's offset.
     *
     * @return The offset in units of the field's size.
     */
    public int offset()
    {
        return this.offset;
    }

    /**
     * Returns the default value's bits.
     *
     * @return The bits stored values are XOR'd with.
     */
    public long defaultBits()
    {
        return this.defaultBits;
    }

    /**
     * Returns the field's discriminant.
     *
     * @return The discriminant, or -1 if the field is not in a union.
     */
    public int discriminant()
    {
        return this.discriminant;
    }

    /**
     * Returns the struct of a struct field or of a list of structs, or the group of a group field.
     *
     * @return The struct, or null.
     */
    public StructSchema struct()
    {
        return this.struct;
    }

    /**
     * Returns the enum of an enum field or of a list of enums.
     *
     * @return The enum, or null.
     */
    public EnumSchema enumSchema()
    {
        return this.enumSchema;
    }

    /**
     * Returns the factory of a list field's lists.
     *
     * @return The factory.
     * @throws IllegalStateException If the field is not a list of a supported element type.
     */
    public ListFactory<?, ?> listFactory()
    {
        if(this.listFactory == null)
        {
            throw new IllegalStateException(this + " is not a list of a supported element type");
        }

        return this.listFactory;
    }

    @Override
    public String toString()
    {
        return (this.owner == null ? "" : this.owner.name() + ".") + this.name;
    }

    /**
     * Returns the list factory for the specified list element type.
     *
     * @param element The list element type.
     * @param struct The struct schema used when the element type is {@link CapnpType#STRUCT}, or null if unavailable.
     * @return The list factory for the element type, or null if the element type is unsupported or a struct factory is unavailable.
     */
    private static ListFactory<?, ?> listFactory(CapnpType element, StructSchema struct)
    {
        return switch(element)
        {
            case VOID -> PrimitiveList.Void.factory;
            case BOOL -> PrimitiveList.Boolean.factory;
            case INT8, UINT8 -> PrimitiveList.Byte.factory;
            case INT16, UINT16, ENUM -> PrimitiveList.Short.factory;
            case INT32, UINT32 -> PrimitiveList.Int.factory;
            case INT64, UINT64 -> PrimitiveList.Long.factory;
            case FLOAT32 -> PrimitiveList.Float.factory;
            case FLOAT64 -> PrimitiveList.Double.factory;
            case TEXT -> TextList.factory;
            case DATA -> DataList.factory;
            case STRUCT -> struct == null ? null : struct.listFactory();
            default -> null;
        };
    }
}
