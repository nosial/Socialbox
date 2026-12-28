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

import org.capnproto.MessageReader;
import org.capnproto.ReaderOptions;
import org.capnproto.Serialize;
import org.capnproto.StructList;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class CapnpSchema
{
    private static final String RESOURCE = "/net/nosial/socialbox/schemas.bin";

    private final Map<String, StructSchema> structs;
    private final Map<String, EnumSchema> enums;
    private final Map<String, Long> constants;

    /**
     * Builds a schema index from a Cap'n Proto schema request message.
     *
     * @param request The schema request message to read.
     */
    private CapnpSchema(MessageReader request)
    {
        Map<Long, StructSchema> structsById = new HashMap<>();
        Map<Long, EnumSchema> enumsById = new HashMap<>();
        Map<String, Long> constants = new HashMap<>();
        List<CapnpStruct.Reader> structNodes = new ArrayList<>();

        CapnpStruct.Reader root = request.getRoot(Bootstrap.REQUEST.factory());
        for(CapnpStruct.Reader node : structs(root, Bootstrap.REQUEST_NODES))
        {
            long id = node.getLong(Bootstrap.NODE_ID);
            String name = node.getText(Bootstrap.NODE_DISPLAY_NAME);
            switch((int) node.getLong(Bootstrap.NODE_WHICH))
            {
                case Bootstrap.NODE_STRUCT ->
                {
                    if(node.getBool(Bootstrap.NODE_IS_GENERIC))
                    {
                        // Generic structs cannot be read without their bindings, and the protocol uses none
                        continue;
                    }

                    int discriminantCount = (int) node.getLong(Bootstrap.STRUCT_DISCRIMINANT_COUNT);
                    structsById.put(id, new StructSchema(id, name, (int) node.getLong(Bootstrap.STRUCT_DATA_WORDS),
                            (int) node.getLong(Bootstrap.STRUCT_POINTER_COUNT),
                            discriminantCount == 0 ? -1 : (int) node.getLong(Bootstrap.STRUCT_DISCRIMINANT_OFFSET)));
                    structNodes.add(node);
                }
                case Bootstrap.NODE_ENUM ->
                {
                    List<String> enumerants = new ArrayList<>();
                    for(CapnpStruct.Reader enumerant : structs(node, Bootstrap.ENUM_ENUMERANTS))
                    {
                        enumerants.add(enumerant.getText(Bootstrap.ENUMERANT_NAME));
                    }

                    enumsById.put(id, new EnumSchema(id, name, List.copyOf(enumerants)));
                }
                case Bootstrap.NODE_CONST ->
                {
                    TypeSchema type = readType(node.getStruct(Bootstrap.CONST_TYPE));
                    if(type.type().isData() && type.type() != CapnpType.VOID)
                    {
                        constants.put(name, readValueBits(node.getStruct(Bootstrap.CONST_VALUE), type.type(), name));
                    }
                }
                default ->
                {
                    // Files, interfaces and annotations carry nothing the codec reads
                }
            }
        }

        for(CapnpStruct.Reader node : structNodes)
        {
            StructSchema owner = structsById.get(node.getLong(Bootstrap.NODE_ID));
            List<FieldSchema> fields = new ArrayList<>();
            for(CapnpStruct.Reader field : structs(node, Bootstrap.STRUCT_FIELDS))
            {
                fields.add(readField(owner, field, structsById, enumsById));
            }

            owner.setFields(fields);
        }

        this.structs = byName(structsById.values(), StructSchema::name);
        this.enums = byName(enumsById.values(), EnumSchema::name);
        this.constants = Collections.unmodifiableMap(constants);
    }

    /**
     * Returns the protocol's schemas, loading them on first use.
     *
     * @return The schemas.
     * @throws IllegalStateException If the compiled schemas are missing from the classpath or malformed.
     */
    public static CapnpSchema get()
    {
        return Holder.INSTANCE;
    }

    /**
     * Returns a struct.
     *
     * @param name The struct's display name, which is its file and path, such as {@code objects/inbox.capnp:InboxItem}.
     * @return The struct.
     * @throws IllegalArgumentException If the schemas have no such struct.
     */
    public StructSchema struct(String name)
    {
        StructSchema struct = this.structs.get(name);
        if(struct == null)
        {
            throw new IllegalArgumentException("The schemas have no struct " + name);
        }

        return struct;
    }

    /**
     * Returns a struct if the schemas have it.
     *
     * @param name The struct's display name.
     * @return The struct, or null.
     */
    public StructSchema findStruct(String name)
    {
        return this.structs.get(name);
    }

    /**
     * Returns an enum.
     *
     * @param name The enum's display name, which is its file and path.
     * @return The enum.
     * @throws IllegalArgumentException If the schemas have no such enum.
     */
    public EnumSchema enumSchema(String name)
    {
        EnumSchema schema = this.enums.get(name);
        if(schema == null)
        {
            throw new IllegalArgumentException("The schemas have no enum " + name);
        }

        return schema;
    }

    /**
     * Returns the value of a numeric constant.
     *
     * @param name The constant's display name, such as {@code core.capnp:errorDetailId}.
     * @return The constant's bits.
     * @throws IllegalArgumentException If the schemas have no such numeric constant.
     */
    public long constant(String name)
    {
        Long value = this.constants.get(name);
        if(value == null)
        {
            throw new IllegalArgumentException("The schemas have no numeric constant " + name);
        }

        return value;
    }

    /**
     * Returns every struct, groups included.
     *
     * @return The structs by display name.
     */
    public Map<String, StructSchema> structs()
    {
        return this.structs;
    }

    /**
     * Reads a field definition from a Cap'n Proto schema node and converts it to a field schema.
     *
     * @param owner the struct schema that owns the field
     * @param field the schema reader containing the field definition
     * @param structs the struct schemas indexed by type ID
     * @param enums the enum schemas indexed by type ID
     * @return the field schema described by the field definition
     */
    private static FieldSchema readField(StructSchema owner, CapnpStruct.Reader field, Map<Long, StructSchema> structs, Map<Long, EnumSchema> enums)
    {
        String name = field.getText(Bootstrap.FIELD_NAME);
        long discriminant = field.getLong(Bootstrap.FIELD_DISCRIMINANT);
        int union = discriminant == Bootstrap.NO_DISCRIMINANT ? -1 : (int) discriminant;
        if(field.getLong(Bootstrap.FIELD_WHICH) == Bootstrap.FIELD_GROUP)
        {
            long groupId = field.getLong(Bootstrap.GROUP_TYPE_ID);
            return new FieldSchema(owner, name, new TypeSchema(CapnpType.GROUP, null, groupId), 0, 0, union,
                    require(structs, groupId, owner, name), null);
        }

        TypeSchema type = readType(field.getStruct(Bootstrap.SLOT_TYPE));
        long defaultBits = 0;
        if(type.type().isData())
        {
            defaultBits = readValueBits(field.getStruct(Bootstrap.SLOT_DEFAULT), type.type(), owner + "." + name);
        }
        else if(field.getBool(Bootstrap.SLOT_HAD_EXPLICIT_DEFAULT))
        {
            throw new IllegalStateException(owner + "." + name + " has a pointer default, which is not supported");
        }

        TypeSchema target = type.type() == CapnpType.LIST ? type.element() : type;
        StructSchema struct = target.type() == CapnpType.STRUCT ? require(structs, target.id(), owner, name) : null;
        EnumSchema enumSchema = target.type() == CapnpType.ENUM ? enums.get(target.id()) : null;
        int offset = (int) field.getLong(Bootstrap.SLOT_OFFSET);
        return new FieldSchema(owner, name, type, offset, defaultBits, union, struct, enumSchema);
    }

    /**
     * Returns the struct readers stored in the specified list field.
     *
     * @param reader the struct reader that contains the list field
     * @param field the field schema identifying the list to read
     * @return the struct readers in the list, or an empty iterable if the list is not present
     */
    private static Iterable<CapnpStruct.Reader> structs(CapnpStruct.Reader reader, FieldSchema field)
    {
        StructList.Reader<CapnpStruct.Reader> list = reader.getList(field);
        return list == null ? List.of() : list;
    }

    /**
     * Reads a Cap'n Proto type descriptor and converts it to a type schema.
     *
     * @param type the schema reader containing the type descriptor
     * @return the type schema described by the descriptor
     */
    private static TypeSchema readType(CapnpStruct.Reader type)
    {
        CapnpType kind = CapnpType.values()[(int) type.getLong(Bootstrap.TYPE_WHICH)];
        return switch(kind)
        {
            case LIST -> new TypeSchema(kind, readType(type.getStruct(Bootstrap.TYPE_LIST_ELEMENT)), 0);
            case ENUM, STRUCT, INTERFACE -> new TypeSchema(kind, null, type.getLong(Bootstrap.TYPE_ID));
            default -> new TypeSchema(kind, null, 0);
        };
    }

    /**
     * Reads the raw bit representation of a scalar Cap'n Proto value.
     *
     * @param value the value reader to read from, or null to read as zero
     * @param type the Cap'n Proto type that determines which value slot is read
     * @param owner the name of the owning schema element, used in the error message when the type is not a data value
     * @return the value bits, or zero for null and void values
     * @throws IllegalStateException if the type is not a scalar data value
     */
    private static long readValueBits(CapnpStruct.Reader value, CapnpType type, String owner)
    {
        if(value == null)
        {
            return 0;
        }

        return switch(type)
        {
            case VOID -> 0;
            case BOOL -> value.getBool(Bootstrap.VALUE_BOOL) ? 1 : 0;
            case INT8, UINT8 -> value.getLong(Bootstrap.VALUE_8);
            case INT16, UINT16, ENUM -> value.getLong(Bootstrap.VALUE_16);
            case INT32, UINT32, FLOAT32 -> value.getLong(Bootstrap.VALUE_32);
            case INT64, UINT64, FLOAT64 -> value.getLong(Bootstrap.VALUE_64);
            default -> throw new IllegalStateException(owner + " is not a data value");
        };
    }

    /**
     * Returns the struct schema with the specified type ID.
     *
     * @param structs the struct schemas indexed by type ID
     * @param id the type ID of the struct to return
     * @param owner the struct schema that contains the reference, used in the error message
     * @param name the name of the referencing member, used in the error message
     * @return the struct schema for the specified type ID
     * @throws IllegalStateException if the type ID does not identify a readable struct schema
     */
    private static StructSchema require(Map<Long, StructSchema> structs, long id, StructSchema owner, String name)
    {
        StructSchema struct = structs.get(id);
        if(struct == null)
        {
            throw new IllegalStateException(owner + "." + name + " refers to a struct that cannot be read (a generic)");
        }

        return struct;
    }

    /**
     * Indexes the supplied values by name.
     *
     * @param <T> the value type
     * @param values the values to index
     * @param name the function that returns the name to use as each value's map key
     * @return an unmodifiable map containing the values indexed by name
     */
    private static <T> Map<String, T> byName(Iterable<T> values, Function<T, String> name)
    {
        Map<String, T> map = new HashMap<>();
        for(T value : values)
        {
            map.put(name.apply(value), value);
        }

        return Collections.unmodifiableMap(map);
    }

    /**
     * Loads the compiled Cap'n Proto schemas from the classpath resource and builds the schema index.
     *
     * @return The loaded schema index.
     * @throws IllegalStateException If the compiled schemas are missing from the classpath or cannot be read.
     */
    private static CapnpSchema load()
    {
        try(InputStream in = CapnpSchema.class.getResourceAsStream(RESOURCE))
        {
            if(in == null)
            {
                throw new IllegalStateException(RESOURCE + " is missing; the build compiles the schemas with capnp");
            }

            byte[] bytes = in.readAllBytes();
            // The request is trusted build output, but its traversal is still bounded by its own size
            ReaderOptions options = new ReaderOptions(bytes.length / 8L * 4 + 1024, 64);
            return new CapnpSchema(Serialize.read(ByteBuffer.wrap(bytes), options));
        }
        catch(IOException e)
        {
            throw new IllegalStateException("Cannot read the compiled schemas " + RESOURCE, e);
        }
    }

    private static final class Holder
    {
        private static final CapnpSchema INSTANCE = load();
    }

    private static final class Bootstrap
    {
        static final int NODE_STRUCT = 1;
        static final int NODE_ENUM = 2;
        static final int NODE_CONST = 4;
        static final int FIELD_GROUP = 1;
        static final long NO_DISCRIMINANT = 0xFFFF;

        static final StructSchema VALUE = new StructSchema(0, "schema.capnp:Value", 2, 1, 0);
        static final StructSchema TYPE = new StructSchema(0, "schema.capnp:Type", 3, 1, 0);
        static final StructSchema ENUMERANT = new StructSchema(0, "schema.capnp:Enumerant", 1, 2, -1);
        static final StructSchema FIELD = new StructSchema(0, "schema.capnp:Field", 3, 4, 4);
        static final StructSchema NODE = new StructSchema(0, "schema.capnp:Node", 6, 6, 6);
        static final StructSchema REQUEST = new StructSchema(0, "schema.capnp:CodeGeneratorRequest", 0, 4, -1);

        static final FieldSchema REQUEST_NODES = field("nodes", CapnpType.LIST, 0, 0, NODE);

        static final FieldSchema NODE_ID = field("id", CapnpType.UINT64, 0, 0, null);
        static final FieldSchema NODE_DISPLAY_NAME = field("displayName", CapnpType.TEXT, 0, 0, null);
        static final FieldSchema NODE_WHICH = field("which", CapnpType.UINT16, 6, 0, null);
        static final FieldSchema NODE_IS_GENERIC = field("isGeneric", CapnpType.BOOL, 288, 0, null);
        static final FieldSchema STRUCT_DATA_WORDS = field("dataWordCount", CapnpType.UINT16, 7, 0, null);
        static final FieldSchema STRUCT_POINTER_COUNT = field("pointerCount", CapnpType.UINT16, 12, 0, null);
        static final FieldSchema STRUCT_DISCRIMINANT_COUNT = field("discriminantCount", CapnpType.UINT16, 15, 0, null);
        static final FieldSchema STRUCT_DISCRIMINANT_OFFSET = field("discriminantOffset", CapnpType.UINT32, 8, 0, null);
        static final FieldSchema STRUCT_FIELDS = field("fields", CapnpType.LIST, 3, 0, FIELD);
        static final FieldSchema ENUM_ENUMERANTS = field("enumerants", CapnpType.LIST, 3, 0, ENUMERANT);
        static final FieldSchema CONST_TYPE = field("type", CapnpType.STRUCT, 3, 0, TYPE);
        static final FieldSchema CONST_VALUE = field("value", CapnpType.STRUCT, 4, 0, VALUE);

        static final FieldSchema ENUMERANT_NAME = field("name", CapnpType.TEXT, 0, 0, null);

        static final FieldSchema FIELD_NAME = field("name", CapnpType.TEXT, 0, 0, null);
        static final FieldSchema FIELD_DISCRIMINANT = field("discriminantValue", CapnpType.UINT16, 1, 0xFFFF, null);
        static final FieldSchema FIELD_WHICH = field("which", CapnpType.UINT16, 4, 0, null);
        static final FieldSchema SLOT_OFFSET = field("offset", CapnpType.UINT32, 1, 0, null);
        static final FieldSchema SLOT_TYPE = field("type", CapnpType.STRUCT, 2, 0, TYPE);
        static final FieldSchema SLOT_DEFAULT = field("defaultValue", CapnpType.STRUCT, 3, 0, VALUE);
        static final FieldSchema SLOT_HAD_EXPLICIT_DEFAULT = field("hadExplicitDefault", CapnpType.BOOL, 128, 0, null);
        static final FieldSchema GROUP_TYPE_ID = field("typeId", CapnpType.UINT64, 2, 0, null);

        static final FieldSchema TYPE_WHICH = field("which", CapnpType.UINT16, 0, 0, null);
        static final FieldSchema TYPE_LIST_ELEMENT = field("elementType", CapnpType.STRUCT, 0, 0, TYPE);
        static final FieldSchema TYPE_ID = field("typeId", CapnpType.UINT64, 1, 0, null);

        static final FieldSchema VALUE_BOOL = field("bool", CapnpType.BOOL, 16, 0, null);
        static final FieldSchema VALUE_8 = field("uint8", CapnpType.UINT8, 2, 0, null);
        static final FieldSchema VALUE_16 = field("uint16", CapnpType.UINT16, 1, 0, null);
        static final FieldSchema VALUE_32 = field("uint32", CapnpType.UINT32, 1, 0, null);
        static final FieldSchema VALUE_64 = field("uint64", CapnpType.UINT64, 1, 0, null);

        /**
         * Creates a bootstrap field schema used while loading the built-in schema definitions.
         *
         * @param name The field name.
         * @param type The field's Cap'n Proto type.
         * @param offset The offset in units of the field's size.
         * @param defaultBits The default value's bits.
         * @param struct The struct of a struct field or of a list of structs.
         * @return The created field schema.
         */
        private static FieldSchema field(String name, CapnpType type, int offset, long defaultBits, StructSchema struct)
        {
            return FieldSchema.bootstrap(name, type, offset, defaultBits, struct);
        }
    }
}
