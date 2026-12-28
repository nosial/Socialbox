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

import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.encoding.capnp.CapnpMapper.Binding;
import net.nosial.socialbox.classes.encoding.capnp.CapnpMapper.Key;
import net.nosial.socialbox.interfaces.EncodedInterface;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.objects.rpc.CapabilityIndex;
import org.capnproto.DataList;
import org.capnproto.PrimitiveList;
import org.capnproto.StructList;
import org.capnproto.Text;
import org.capnproto.TextList;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

final class CapnpConverters
{
    interface Converter
    {
        void write(CapnpStruct.Builder builder, FieldSchema field, Object value);

        Object read(CapnpStruct.Reader reader, FieldSchema field);
    }

    interface ElementConverter
    {
        void write(Object list, int index, Object value);

        Object read(Object list, int index);

        /**
         * Returns whether the list may hold null items, which only lists of records may.
         *
         * @return True if null items are written and read back.
         */
        default boolean acceptsNull()
        {
            return false;
        }
    }

    /**
     * Creates a converter that maps values between the specified Java type and the
     * supplied Cap'n Proto field schema.
     * <p>
     * The returned converter handles compatible primitive values, enums,
     * capability indexes, collections, map-like list encodings, and structured
     * values. If no compatible conversion can be resolved, an exception is thrown.
     *
     * @param type the Java type to convert to and from
     * @param field the Cap'n Proto field schema describing the serialized field
     * @param where a descriptive location used in validation and error messages
     * @param pending bindings that are currently being resolved, used to handle recursive or deferred type bindings
     * @return a converter capable of writing Java values to the field and reading field values back into Java values
     * @throws IllegalStateException if the Java type is not compatible with the Cap'n Proto field type
     */
    static Converter converter(Type type, FieldSchema field, String where, Map<Key, Binding> pending)
    {
        Class<?> raw = CapnpMapper.rawClass(type);
        CapnpType capnp = field.type();
        if(capnp == CapnpType.BOOL && (raw == boolean.class || raw == Boolean.class))
        {
            return new Converter()
            {
                public void write(CapnpStruct.Builder builder, FieldSchema f, Object value)
                {
                    builder.setBool(f, (Boolean) value);
                }

                public Object read(CapnpStruct.Reader reader, FieldSchema f)
                {
                    return reader.getBool(f);
                }
            };
        }

        if(isInteger(capnp) && isInteger(raw))
        {
            return new Converter()
            {
                public void write(CapnpStruct.Builder builder, FieldSchema f, Object value)
                {
                    builder.setLong(f, ((Number) value).longValue());
                }

                public Object read(CapnpStruct.Reader reader, FieldSchema f)
                {
                    return narrow(reader.getLong(f), raw);
                }
            };
        }

        if((capnp == CapnpType.FLOAT32 || capnp == CapnpType.FLOAT64) && isFloat(raw))
        {
            return new Converter()
            {
                public void write(CapnpStruct.Builder builder, FieldSchema f, Object value)
                {
                    builder.setDouble(f, ((Number) value).doubleValue());
                }

                public Object read(CapnpStruct.Reader reader, FieldSchema f)
                {
                    double value = reader.getDouble(f);
                    return raw == float.class || raw == Float.class ? (Object) (float) value : (Object) value;
                }
            };
        }

        if(capnp == CapnpType.ENUM && raw.isEnum())
        {
            Object[] constants = checkEnum(raw, field.enumSchema(), where);
            return new Converter()
            {
                public void write(CapnpStruct.Builder builder, FieldSchema f, Object value)
                {
                    builder.setLong(f, ((Enum<?>) value).ordinal());
                }

                public Object read(CapnpStruct.Reader reader, FieldSchema f)
                {
                    return enumConstant(raw, constants, (int) reader.getLong(f));
                }
            };
        }

        if(capnp == CapnpType.ANY_POINTER && raw == CapabilityIndex.class)
        {
            return new Converter()
            {
                public void write(CapnpStruct.Builder builder, FieldSchema f, Object value)
                {
                    builder.setCapability(f, ((CapabilityIndex) value).index());
                }

                public Object read(CapnpStruct.Reader reader, FieldSchema f)
                {
                    return new CapabilityIndex(reader.getCapability(f));
                }
            };
        }

        if(capnp == CapnpType.LIST && isCollection(type))
        {
            ElementConverter element = elementConverter(elementType(type), field, where, pending);
            boolean set = Set.class.isAssignableFrom(raw);
            return new Converter()
            {
                public void write(CapnpStruct.Builder builder, FieldSchema f, Object value)
                {
                    Collection<?> items = (Collection<?>) value;
                    Object list = builder.initList(f, items.size());
                    int i = 0;
                    for(Object item : items)
                    {
                        if(item == null && !element.acceptsNull())
                        {
                            throw new NullPointerException("Lists cannot hold null");
                        }

                        element.write(list, i++, item);
                    }
                }

                public Object read(CapnpStruct.Reader reader, FieldSchema f)
                {
                    org.capnproto.ListReader list = reader.getList(f);
                    Collection<Object> items = set ? new LinkedHashSet<>() : new ArrayList<>(list.size());
                    for(int i = 0; i < list.size(); i++)
                    {
                        items.add(element.read(list, i));
                    }

                    return items;
                }
            };
        }

        if(capnp == CapnpType.LIST && Map.class.isAssignableFrom(raw) && !isPlainMap(type))
        {
            return mapConverter(type, field, where, pending);
        }

        ElementConverter single = valueConverter(type, capnp, field.struct(), where, pending);
        if(single == null)
        {
            throw new IllegalStateException(where + " (" + type.getTypeName() + ") does not match its field type " +
                    capnp);
        }

        return new Converter()
        {
            public void write(CapnpStruct.Builder builder, FieldSchema f, Object value)
            {
                single.write(new FieldTarget(builder, f), 0, value);
            }

            public Object read(CapnpStruct.Reader reader, FieldSchema f)
            {
                return single.read(new FieldSource(reader, f), 0);
            }
        };
    }

    /**
     * The field of a struct being written, seen by value converters as a one-element list.
     *
     * @param builder The struct.
     * @param field The field.
     */
    record FieldTarget(CapnpStruct.Builder builder, FieldSchema field)
    {
    }

    /**
     * The field of a struct being read, seen by value converters as a one-element list.
     *
     * @param reader The struct.
     * @param field The field.
     */
    record FieldSource(CapnpStruct.Reader reader, FieldSchema field)
    {
    }

    /**
     * Creates an element converter for values of the specified Java type and Cap'n Proto type.
     * <p>
     * Supports direct text conversion for strings, parsed text conversion for types with a
     * compatible parser, data conversion for byte arrays, and struct conversion for supported
     * structured values such as UUIDs, plain values, and records.
     *
     * @param type the Java type to convert to and from
     * @param capnp the Cap'n Proto type expected for the value
     * @param struct the struct schema to use when converting struct values
     * @param where a description of the current binding location, used in conversion errors
     * @param pending bindings currently being resolved, used to handle recursive record conversion
     * @return an element converter for the supplied type combination, or null if no converter is available
     */
    static ElementConverter valueConverter(Type type, CapnpType capnp, StructSchema struct, String where, Map<Key, Binding> pending)
    {
        Class<?> raw = CapnpMapper.rawClass(type);
        if(capnp == CapnpType.TEXT && raw == String.class)
        {
            return new ElementConverter()
            {
                public void write(Object target, int index, Object value)
                {
                    writeText(target, index, (String) value);
                }

                public Object read(Object source, int index)
                {
                    return readText(source, index);
                }
            };
        }

        if(capnp == CapnpType.TEXT)
        {
            MethodHandle parse = parser(raw);
            if(parse == null)
            {
                return null;
            }

            return new ElementConverter()
            {
                public void write(Object target, int index, Object value)
                {
                    // A named enum's text is its wire name, which its parse reads back
                    writeText(target, index, value instanceof NamedEnumInterface named ? named.getName() : value.toString());
                }

                public Object read(Object source, int index)
                {
                    String text = readText(source, index);
                    try
                    {
                        return parse.invoke(text);
                    }
                    catch(RuntimeException e)
                    {
                        throw e;
                    }
                    catch(Throwable e)
                    {
                        throw new IllegalArgumentException("Invalid " + raw.getSimpleName(), e);
                    }
                }
            };
        }

        if(capnp == CapnpType.DATA && raw == byte[].class)
        {
            return new ElementConverter()
            {
                public void write(Object target, int index, Object value)
                {
                    if(target instanceof FieldTarget(CapnpStruct.Builder builder, FieldSchema f))
                    {
                        builder.setData(f, (byte[]) value);
                    }
                    else
                    {
                        ((DataList.Builder) target).set(index, new org.capnproto.Data.Reader((byte[]) value));
                    }
                }

                public Object read(Object source, int index)
                {
                    if(source instanceof FieldSource(CapnpStruct.Reader reader, FieldSchema f))
                    {
                        return reader.getData(f);
                    }

                    return ((DataList.Reader) source).get(index).toArray();
                }
            };
        }

        if(capnp == CapnpType.DATA && EncodedInterface.class.isAssignableFrom(raw))
        {
            ElementConverter bytes = valueConverter(byte[].class, capnp, null, where, pending);
            return new ElementConverter()
            {
                public void write(Object target, int index, Object value)
                {
                    bytes.write(target, index, Capnp.encode(value));
                }

                public Object read(Object source, int index)
                {
                    return Capnp.decodeContent((byte[]) bytes.read(source, index), raw);
                }
            };
        }

        if(capnp != CapnpType.STRUCT || struct == null)
        {
            return null;
        }

        StructConverter converter;
        if(raw == UUID.class)
        {
            converter = new UuidConverter(struct, where);
        }
        else if(isPlainValue(type))
        {
            converter = new PlainValueConverter(struct, where);
        }
        else if(raw.isRecord())
        {
            converter = new RecordConverter(CapnpMapper.bind(new Key(type, struct), pending));
        }
        else
        {
            return null;
        }

        boolean nullable = converter instanceof RecordConverter;
        return new ElementConverter()
        {
            public void write(Object target, int index, Object value)
            {
                if(value == null && nullable && !(target instanceof FieldTarget))
                {
                    return;
                }

                CapnpStruct.Builder builder = target instanceof FieldTarget(CapnpStruct.Builder parent, FieldSchema f)
                        ? parent.initStruct(f) : listElement(target, index);
                converter.write(Objects.requireNonNull(value, "Lists cannot hold null"), builder);
            }

            public Object read(Object source, int index)
            {
                if(source instanceof FieldSource(CapnpStruct.Reader parent, FieldSchema f))
                {
                    return converter.read(parent.getStruct(f));
                }

                CapnpStruct.Reader reader = ((StructList.Reader<CapnpStruct.Reader>) source).get(index);
                return nullable && reader.isEmpty() ? null : converter.read(reader);
            }

            public boolean acceptsNull()
            {
                return nullable;
            }
        };
    }

    /**
     * Retrieves the structure builder at the specified index from the given struct list builder.
     *
     * @param list the struct list builder containing CapnpStruct.Builder elements
     * @param index the zero-based index of the element to retrieve
     * @return the CapnpStruct.Builder at the specified index
     */
    @SuppressWarnings("unchecked")
    static CapnpStruct.Builder listElement(Object list, int index)
    {
        return ((StructList.Builder<CapnpStruct.Builder>) list).get(index);
    }

    /**
     * Writes a text value to the specified target. The target can either be a field in a Cap'n Proto
     * struct or an element in a Cap'n Proto text list.
     *
     * @param target The target where the text value should be written. This can either be an instance
     *               of {@code FieldTarget} representing a field in a Cap'n Proto struct, or a
     *               {@code TextList.Builder} representing a list of text elements.
     * @param index The index of the element within the text list if the target is a
     *              {@code TextList.Builder}. This parameter is ignored if the target is a {@code FieldTarget}.
     * @param value The text value to write to the target.
     */
    static void writeText(Object target, int index, String value)
    {
        if(target instanceof FieldTarget(CapnpStruct.Builder builder, FieldSchema field))
        {
            builder.setText(field, value);
        }
        else
        {
            ((TextList.Builder) target).set(index, new Text.Reader(value));
        }
    }

    /**
     * Reads a text value from the specified source. The source can either be a field in a Cap'n Proto
     * struct or an element in a Cap'n Proto text list.
     *
     * @param source The source object from which the text value should be read. This can either be
     *               an instance of {@code FieldSource}, which represents a field in a Cap'n Proto
     *               struct, or a {@code TextList.Reader}, which represents a list of text elements.
     * @param index The index of the element within the text list if the source is a
     *              {@code TextList.Reader}. This parameter is ignored if the source is a
     *              {@code FieldSource}.
     * @return The text value retrieved from the specified source.
     */
    static String readText(Object source, int index)
    {
        if(source instanceof FieldSource(CapnpStruct.Reader reader, FieldSchema field))
        {
            return reader.getText(field);
        }

        return ((TextList.Reader) source).get(index).toString();
    }

    /**
     * Creates an {@link ElementConverter} for writing and reading elements in a Cap'n Proto list
     * based on the provided type and field schema. Determines the appropriate conversions based
     * on the element's type, handling primitive types, enums, and other custom mappings.
     *
     * @param type The Java {@link Type} of the elements in the list.
     * @param field The {@link FieldSchema} representing the field's metadata in the Cap'n Proto schema.
     * @param where A string describing the context of the operation for error reporting.
     * @param pending A map of bindings used for resolving pending conversions during type mapping.
     * @return An instance of {@link ElementConverter} capable of writing and reading elements of the specified type.
     * @throws IllegalStateException If the type and field's element type are incompatible.
     */
    static ElementConverter elementConverter(Type type, FieldSchema field, String where, Map<Key, Binding> pending)
    {
        Class<?> raw = CapnpMapper.rawClass(type);
        CapnpType element = field.elementType();
        if(element == CapnpType.ENUM && raw.isEnum())
        {
            Object[] constants = checkEnum(raw, field.enumSchema(), where);
            return new ElementConverter()
            {
                public void write(Object list, int index, Object value)
                {
                    ((PrimitiveList.Short.Builder) list).set(index, (short) ((Enum<?>) value).ordinal());
                }

                public Object read(Object list, int index)
                {
                    return enumConstant(raw, constants, ((PrimitiveList.Short.Reader) list).get(index) & 0xFFFF);
                }
            };
        }

        if(element == CapnpType.INT64 || element == CapnpType.UINT64)
        {
            if(raw == Long.class)
            {
                return new ElementConverter()
                {
                    public void write(Object list, int index, Object value)
                    {
                        ((PrimitiveList.Long.Builder) list).set(index, (Long) value);
                    }

                    public Object read(Object list, int index)
                    {
                        return ((PrimitiveList.Long.Reader) list).get(index);
                    }
                };
            }
        }

        if(element == CapnpType.INT32 && raw == Integer.class)
        {
            return new ElementConverter()
            {
                public void write(Object list, int index, Object value)
                {
                    ((PrimitiveList.Int.Builder) list).set(index, (Integer) value);
                }

                public Object read(Object list, int index)
                {
                    return ((PrimitiveList.Int.Reader) list).get(index);
                }
            };
        }

        ElementConverter converter = valueConverter(type, element, field.struct(), where, pending);
        if(converter == null)
        {
            throw new IllegalStateException(where + " holds " + type.getTypeName() +
                    ", which does not match the field's element type " + element);
        }

        return converter;
    }

    /**
     * Creates a {@link Converter} for mapping key-value pairs in a Cap'n Proto map field.
     * Ensures that the field is a list of key-value structs and maps the provided Java keys
     * and values to the corresponding Cap'n Proto representation.
     *
     * @param type The {@link Type} of the map, representing the Java types of keys and values.
     * @param field The {@link FieldSchema} representing the Cap'n Proto field containing the map.
     * @param where A string describing the context of the operation for error reporting.
     * @param pending A map of bindings used for resolving pending conversions during type mapping.
     * @return A {@link Converter} capable of writing and reading key-value pairs to/from the Cap'n Proto representation of the map.
     * @throws IllegalStateException If the field is not a valid map field (a list of key-value structs).
     */
    static Converter mapConverter(Type type, FieldSchema field, String where, Map<Key, Binding> pending)
    {
        if(field.elementType() != CapnpType.STRUCT || !(type instanceof ParameterizedType parameterized))
        {
            throw new IllegalStateException(where + " is a map, so its field must be a list of key/value structs");
        }

        StructSchema entry = field.struct();
        FieldSchema keyField = entry.field("key");
        FieldSchema valueField = entry.field("value");
        Converter key = converter(parameterized.getActualTypeArguments()[0], keyField, where + " key", pending);
        Converter value = converter(parameterized.getActualTypeArguments()[1], valueField, where + " value", pending);
        FieldSchema valuePresence = entry.fields().get("hasValue");
        return new Converter()
        {
            public void write(CapnpStruct.Builder builder, FieldSchema f, Object map)
            {
                Map<?, ?> entries = (Map<?, ?>) map;
                StructList.Builder<CapnpStruct.Builder> list = builder.initList(f, entries.size());
                int i = 0;
                for(Map.Entry<?, ?> item : entries.entrySet())
                {
                    CapnpStruct.Builder element = list.get(i++);
                    key.write(element, keyField, Objects.requireNonNull(item.getKey(), "Map keys cannot be null"));
                    if(item.getValue() != null)
                    {
                        value.write(element, valueField, item.getValue());
                        if(valuePresence != null)
                        {
                            element.setBool(valuePresence, true);
                        }
                    }
                }
            }

            public Object read(CapnpStruct.Reader reader, FieldSchema f)
            {
                StructList.Reader<CapnpStruct.Reader> list = reader.getList(f);
                Map<Object, Object> map = new LinkedHashMap<>();
                for(CapnpStruct.Reader element : list)
                {
                    boolean present = valuePresence != null ? element.getBool(valuePresence) : element.has(valueField);
                    map.put(key.read(element, keyField), present ? value.read(element, valueField) : null);
                }

                return map;
            }
        };
    }

    static final class UnionListConverter implements Converter
    {
        final Map<FieldSchema, Binding> members = new LinkedHashMap<>();
        private final Map<Class<?>, FieldSchema> byType = new HashMap<>();
        private final String where;

        UnionListConverter(StructSchema struct, String where, Map<Key, Binding> pending)
        {
            this.where = where;
            for(FieldSchema field : struct.fields().values())
            {
                boolean structList = field.type() == CapnpType.LIST && field.elementType() == CapnpType.STRUCT;
                if(field.discriminant() >= 0 && structList)
                {
                    Class<?> type = classOf(field.struct(), where);
                    this.members.put(field, CapnpMapper.bind(new Key(type, field.struct()), pending));
                    this.byType.put(type, field);
                }
            }

            if(this.members.isEmpty())
            {
                throw new IllegalStateException(where + " has no field, and " + struct + " has no union of lists");
            }
        }

        @Override
        public void write(CapnpStruct.Builder builder, FieldSchema ignored, Object value)
        {
            List<?> items = (List<?>) value;
            if(items.isEmpty())
            {
                return;
            }

            FieldSchema member = this.byType.get(items.getFirst().getClass());
            if(member == null)
            {
                throw new IllegalArgumentException(this.where + " cannot hold " + items.getFirst().getClass());
            }

            Binding binding = this.members.get(member);
            StructList.Builder<CapnpStruct.Builder> list = builder.initList(member, items.size());
            for(int i = 0; i < items.size(); i++)
            {
                if(items.get(i).getClass() != items.getFirst().getClass())
                {
                    throw new IllegalArgumentException(this.where + " holds items of more than one type");
                }

                binding.write(items.get(i), list.get(i));
            }
        }

        @Override
        public Object read(CapnpStruct.Reader reader, FieldSchema ignored)
        {
            int which = reader.which();
            for(Map.Entry<FieldSchema, Binding> member : this.members.entrySet())
            {
                if(member.getKey().discriminant() == which)
                {
                    StructList.Reader<CapnpStruct.Reader> list = reader.getList(member.getKey());
                    List<Object> items = new ArrayList<>(list == null ? 0 : list.size());
                    if(list != null)
                    {
                        for(CapnpStruct.Reader element : list)
                        {
                            items.add(member.getValue().read(element));
                        }
                    }

                    return items;
                }
            }

            return new ArrayList<>();
        }
    }

    /**
     * Returns the record class a struct names by convention, the reverse of structOf(Type)
     *
     * @param struct The struct.
     * @param where What is being bound, for the error.
     * @return The record class.
     */
    static Class<?> classOf(StructSchema struct, String where)
    {
        String name = struct.name();
        int colon = name.indexOf(':');
        String file = name.substring(0, colon).replace(".capnp", "").replace('/', '.');
        String className = CapnpMapper.PACKAGE + file + "." + name.substring(colon + 1).replace('.', '$');
        try
        {
            return Class.forName(className);
        }
        catch(ClassNotFoundException e)
        {
            throw new IllegalStateException(where + " needs the record " + className + " for " + struct, e);
        }
    }

    /**
     * Writes and reads one struct value.
     */
    interface StructConverter
    {
        void write(Object value, CapnpStruct.Builder builder);

        Object read(CapnpStruct.Reader reader);
    }

    /**
     * A record in its bound struct.
     *
     * @param binding The binding.
     */
    record RecordConverter(Binding binding) implements StructConverter
    {
        @Override
        public void write(Object value, CapnpStruct.Builder builder)
        {
            this.binding.write(value, builder);
        }

        @Override
        public Object read(CapnpStruct.Reader reader)
        {
            return this.binding.read(reader);
        }
    }

    /**
     * A UUID in the struct {@code Uuid}, as its high and low 64 bits.
     */
    static final class UuidConverter implements StructConverter
    {
        private final FieldSchema hi;
        private final FieldSchema lo;

        private UuidConverter(StructSchema struct, String where)
        {
            this.hi = require(struct, "hi", where);
            this.lo = require(struct, "lo", where);
        }

        @Override
        public void write(Object value, CapnpStruct.Builder builder)
        {
            UUID uuid = (UUID) value;
            builder.setLong(this.hi, uuid.getMostSignificantBits());
            builder.setLong(this.lo, uuid.getLeastSignificantBits());
        }

        @Override
        public Object read(CapnpStruct.Reader reader)
        {
            return new UUID(reader.getLong(this.hi), reader.getLong(this.lo));
        }
    }

    static final class PlainValueConverter implements StructConverter
    {
        private final FieldSchema isNull;
        private final FieldSchema bool;
        private final FieldSchema integer;
        private final FieldSchema floating;
        private final FieldSchema text;
        private final FieldSchema data;
        private final FieldSchema list;
        private final FieldSchema map;
        private final FieldSchema key;
        private final FieldSchema value;

        PlainValueConverter(StructSchema struct, String where)
        {
            this.isNull = require(struct, "null", where);
            this.bool = require(struct, "bool", where);
            this.integer = require(struct, "int", where);
            this.floating = require(struct, "float", where);
            this.text = require(struct, "text", where);
            this.data = require(struct, "data", where);
            this.list = require(struct, "list", where);
            this.map = require(struct, "map", where);
            this.key = require(this.map.struct(), "key", where);
            this.value = require(this.map.struct(), "value", where);
        }

        @Override
        public void write(Object value, CapnpStruct.Builder builder)
        {
            switch(value)
            {
                case null -> builder.setVoid(this.isNull);
                case Boolean bool -> builder.setBool(this.bool, bool);
                case Float number -> builder.setDouble(this.floating, number);
                case Double number -> builder.setDouble(this.floating, number);
                case Number number -> builder.setLong(this.integer, number.longValue());
                case CharSequence chars -> builder.setText(this.text, chars.toString());
                case byte[] bytes -> builder.setData(this.data, bytes);
                case List<?> items ->
                {
                    StructList.Builder<CapnpStruct.Builder> elements = builder.initList(this.list, items.size());
                    for(int i = 0; i < items.size(); i++)
                    {
                        this.write(items.get(i), elements.get(i));
                    }
                }
                case Map<?, ?> entries ->
                {
                    StructList.Builder<CapnpStruct.Builder> fields = builder.initList(this.map, entries.size());
                    int i = 0;
                    for(Map.Entry<?, ?> entry : entries.entrySet())
                    {
                        CapnpStruct.Builder field = fields.get(i++);
                        field.setText(this.key, String.valueOf(entry.getKey()));
                        this.write(entry.getValue(), field.initStruct(this.value));
                    }
                }
                // Typed values (records, enums, keys) travel as their plain form
                default -> this.write(Codec.toPlain(value), builder);
            }
        }

        /**
         * Reads a plain value from the supplied Cap'n Proto struct reader and converts it to the
         * corresponding Java representation.
         *
         * @param reader the Cap'n Proto struct reader containing the encoded value
         * @return the decoded value, or {@code null} when the encoded value represents null
         * @throws IllegalArgumentException if the encoded value type discriminant is not recognized
         */
        @Override
        public Object read(CapnpStruct.Reader reader)
        {
            int which = reader.which();
            if(which == this.isNull.discriminant())
            {
                return null;
            }
            else if(which == this.bool.discriminant())
            {
                return reader.getBool(this.bool);
            }
            else if(which == this.integer.discriminant())
            {
                return reader.getLong(this.integer);
            }
            else if(which == this.floating.discriminant())
            {
                return reader.getDouble(this.floating);
            }
            else if(which == this.text.discriminant())
            {
                return reader.getText(this.text);
            }
            else if(which == this.data.discriminant())
            {
                // Plain binary values are base64url text, as typed values expect them when converted
                byte[] bytes = reader.getData(this.data);
                return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes == null ? new byte[0] : bytes);
            }
            else if(which == this.list.discriminant())
            {
                StructList.Reader<CapnpStruct.Reader> elements = reader.getList(this.list);
                List<Object> items = new ArrayList<>();
                if(elements != null)
                {
                    for(CapnpStruct.Reader element : elements)
                    {
                        items.add(this.read(element));
                    }
                }

                return items;
            }
            else if(which == this.map.discriminant())
            {
                StructList.Reader<CapnpStruct.Reader> fields = reader.getList(this.map);
                Map<String, Object> entries = new LinkedHashMap<>();
                if(fields != null)
                {
                    for(CapnpStruct.Reader field : fields)
                    {
                        CapnpStruct.Reader inner = field.getStruct(this.value);
                        entries.put(field.getText(this.key), inner == null ? null : this.read(inner));
                    }
                }

                return entries;
            }

            throw new IllegalArgumentException("Unknown value type " + which);
        }
    }

    /**
     * Returns the field with the specified name from the supplied struct schema.
     *
     * @param struct the struct schema that must contain the field
     * @param name the name of the required field
     * @param where a description of the current binding location, used in the error message if the field is missing
     * @return the field schema for the specified field name
     * @throws IllegalStateException if the struct schema does not contain a field with the specified name
     */
    static FieldSchema require(StructSchema struct, String name, String where)
    {
        FieldSchema field = struct.fields().get(name);
        if(field == null)
        {
            throw new IllegalStateException(where + " is bound to " + struct + ", which has no field '" + name + "'");
        }

        return field;
    }

    /**
     * Verifies that the specified Java enum type matches the supplied Cap'n Proto enum schema.
     * The schema must be present, must contain the same number of enumerants as the Java enum
     * has constants, and each schema enumerant must match the corresponding Java enum constant
     * name after conversion to the expected Cap'n Proto enumerant form.
     *
     * @param type the Java enum type to validate
     * @param schema the Cap'n Proto enum schema to compare against
     * @param where a description of the current binding location, used in error messages
     * @return the enum constants of the specified Java enum type, in declaration order
     * @throws IllegalStateException if the schema is missing or does not match the Java enum constants
     */
    static Object[] checkEnum(Class<?> type, EnumSchema schema, String where)
    {
        Object[] constants = type.getEnumConstants();
        if(schema == null)
        {
            throw new IllegalStateException(where + " is an enum, but its field is not");
        }

        List<String> enumerants = schema.enumerants();
        if(enumerants.size() != constants.length)
        {
            throw new IllegalStateException(schema.name() + " has " + enumerants.size() + " enumerants, but " +
                    type.getName() + " has " + constants.length + " constants");
        }

        for(int i = 0; i < constants.length; i++)
        {
            String expected = enumerant(((Enum<?>) constants[i]).name());
            if(!enumerants.get(i).equals(expected))
            {
                throw new IllegalStateException(schema.name() + " enumerant " + i + " is '" + enumerants.get(i) +
                        "', but " + type.getName() + " has '" + expected + "' there");
            }
        }

        return constants;
    }

    /**
     * Returns the enum constant for the specified ordinal, or the enum type's default
     * constant when the ordinal is not known to this side.
     *
     * @param type the enum type that owns the constants
     * @param constants the available enum constants for the type
     * @param ordinal the ordinal of the constant to return
     * @return the enum constant for the ordinal, or the enum type's default constant when the ordinal is outside the available constants
     * @throws IllegalArgumentException if the ordinal is outside the available constants and the enum type has no default constant
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static Object enumConstant(Class<?> type, Object[] constants, int ordinal)
    {
        if(ordinal < constants.length)
        {
            return constants[ordinal];
        }

        // An enumerant this side does not know (a newer peer's) becomes the enum's default constant
        Object fallback = NamedEnumInterface.getDefault((Class) type);
        if(fallback == null)
        {
            throw new IllegalArgumentException("Unknown " + type.getSimpleName() + " " + ordinal);
        }

        return fallback;
    }

    /**
     * Returns the enumerant name of a Java constant, its lower camel case ({@code SESSION_ADD} is {@code sessionAdd}).
     *
     * @param constant The constant's name.
     * @return The enumerant name.
     */
    static String enumerant(String constant)
    {
        StringBuilder name = new StringBuilder();
        boolean upper = false;
        for(char c : constant.toLowerCase(Locale.ROOT).toCharArray())
        {
            if(c == '_')
            {
                upper = true;
                continue;
            }

            name.append(upper ? Character.toUpperCase(c) : c);
            upper = false;
        }

        return name.toString();
    }

    /**
     * Finds a public static {@code parse} method on the specified type that accepts a
     * single {@link String} argument and returns an instance of that type.
     *
     * @param type the type to inspect for a compatible {@code parse(String)} method
     * @return a method handle for the matching {@code parse} method, or {@code null} if no such method is available
     */
    static MethodHandle parser(Class<?> type)
    {
        try
        {
            return MethodHandles.publicLookup().findStatic(type, "parse", MethodType.methodType(type, String.class));
        }
        catch(ReflectiveOperationException e)
        {
            return null;
        }
    }

    /**
     * Converts the specified long value to the requested numeric type when the type
     * is int, short, or byte, including their wrapper classes. If the requested type
     * is not one of those supported narrower types, the original long value is
     * returned.
     *
     * @param value the long value to convert
     * @param type the target primitive or wrapper type
     * @return the converted value as an Integer, Short, or Byte when applicable; otherwise the original value as a Long
     */
    static Object narrow(long value, Class<?> type)
    {
        if(type == int.class || type == Integer.class)
        {
            return (int) value;
        }
        else if(type == short.class || type == Short.class)
        {
            return (short) value;
        }
        else if(type == byte.class || type == Byte.class)
        {
            return (byte) value;
        }

        return value;
    }

    /**
     * Determines whether the specified Cap'n Proto type represents an integer type.
     *
     * @param type the Cap'n Proto type to check
     * @return true if the type is a signed or unsigned integer type; false otherwise
     */
    static boolean isInteger(CapnpType type)
    {
        return switch(type)
        {
            case INT8, INT16, INT32, INT64, UINT8, UINT16, UINT32, UINT64 -> true;
            default -> false;
        };
    }

    /**
     * Determines whether the specified class represents a supported integer type.
     * Supported types are long, int, short, byte, and their corresponding wrapper classes.
     *
     * @param type the class to test, may be null
     * @return true if the specified class is a supported integer primitive or wrapper type; false otherwise
     */
    static boolean isInteger(Class<?> type)
    {
        return type == long.class || type == Long.class || type == int.class || type == Integer.class ||
                type == short.class || type == Short.class || type == byte.class || type == Byte.class;
    }

    /**
     * Determines whether the specified class represents a floating-point type.
     *
     * @param type the class to check
     * @return true if the class is double, Double, float, or Float; false otherwise
     */
    static boolean isFloat(Class<?> type)
    {
        return type == double.class || type == Double.class || type == float.class || type == Float.class;
    }

    /**
     * Determines whether the specified type represents a collection type that is not
     * treated as a plain value.
     *
     * @param type the type to evaluate
     * @return true if the type is assignable to {@link Collection} and is not a plain value; false otherwise
     */
    static boolean isCollection(Type type)
    {
        return Collection.class.isAssignableFrom(CapnpMapper.rawClass(type)) && !isPlainValue(type);
    }

    /**
     * Determines whether the specified type represents a plain value type.
     * A type is considered plain when it is Object, a plain map type, or a
     * parameterized List whose element type is Object.
     *
     * @param type the type to evaluate
     * @return true if the type is considered a plain value type; false otherwise
     */
    static boolean isPlainValue(Type type)
    {
        if(type == Object.class || isPlainMap(type))
        {
            return true;
        }

        return type instanceof ParameterizedType parameterized && parameterized.getRawType() == List.class &&
                parameterized.getActualTypeArguments()[0] == Object.class;
    }

    /**
     * Determines whether the specified type represents a parameterized {@code Map}
     * whose raw type is {@code Map} and whose type arguments are exactly
     * {@code String} and {@code Object}.
     *
     * @param type the type to inspect
     * @return {@code true} if the type is exactly {@code Map<String, Object>};
     *         {@code false} otherwise
     */
    static boolean isPlainMap(Type type)
    {
        return type instanceof ParameterizedType parameterized && parameterized.getRawType() == Map.class &&
                parameterized.getActualTypeArguments()[0] == String.class &&
                parameterized.getActualTypeArguments()[1] == Object.class;
    }

    /**
     * Returns the first actual type argument of the specified parameterized type.
     *
     * @param type the type whose element type is to be resolved
     * @return the first actual type argument of the specified parameterized type
     * @throws IllegalStateException if the specified type is not a parameterized type
     */
    static Type elementType(Type type)
    {
        if(type instanceof ParameterizedType parameterized)
        {
            return parameterized.getActualTypeArguments()[0];
        }

        throw new IllegalStateException(type.getTypeName() + " has no element type");
    }
}
