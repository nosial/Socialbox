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

import net.nosial.socialbox.annotations.ClientSide;
import net.nosial.socialbox.classes.encoding.capnp.CapnpConverters.Converter;
import net.nosial.socialbox.classes.encoding.capnp.CapnpConverters.PlainValueConverter;
import net.nosial.socialbox.classes.encoding.capnp.CapnpConverters.UnionListConverter;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class CapnpMapper
{
    static final String PACKAGE = "net.nosial.socialbox.";
    private static final Map<Key, Binding> BINDINGS = new ConcurrentHashMap<>();
    private static final Object BINDING_LOCK = new Object();

    /**
     * Returns the struct a record type is bound to by convention.
     *
     * @param type The record type, a class or a parameterized generic record.
     * @return The struct.
     * @throws IllegalArgumentException If the schemas have no such struct.
     */
    public static StructSchema structOf(Type type)
    {
        Class<?> raw = rawClass(type);
        String name = raw.getName();
        if(!name.startsWith(PACKAGE))
        {
            throw new IllegalArgumentException(name + " is not a protocol type");
        }

        String packageName = raw.getPackageName();
        String file = packageName.substring(PACKAGE.length()).replace('.', '/') + ".capnp";
        StringBuilder path = new StringBuilder(name.substring(packageName.length() + 1).replace('$', '.'));
        if(type instanceof ParameterizedType parameterized)
        {
            path.append("Of");
            for(Type argument : parameterized.getActualTypeArguments())
            {
                path.append(rawClass(argument).getSimpleName());
            }
        }

        return CapnpSchema.get().struct(file + ":" + path);
    }

    /**
     * Returns the binding of a record type to its struct.
     *
     * @param type The record type.
     * @return The binding.
     */
    public static Binding bind(Type type)
    {
        return bind(type, structOf(type));
    }

    /**
     * Returns the binding of a record type to a struct, binding every record it contains as well.
     *
     * @param type The record type.
     * @param struct The struct.
     * @return The binding.
     * @throws IllegalStateException If the record and the struct do not match.
     */
    public static Binding bind(Type type, StructSchema struct)
    {
        Key key = new Key(type, struct);
        Binding binding = BINDINGS.get(key);
        if(binding != null)
        {
            return binding;
        }

        synchronized(BINDING_LOCK)
        {
            Map<Key, Binding> pending = new HashMap<>();
            binding = bind(key, pending);
            BINDINGS.putAll(pending);
            return binding;
        }
    }

    /**
     * Writes a record into a struct.
     *
     * @param value The record.
     * @param builder The struct, of the record's bound struct.
     */
    public static void write(Object value, CapnpStruct.Builder builder)
    {
        bind(value.getClass(), builder.schema()).write(value, builder);
    }

    /**
     * Reads a record from a struct.
     *
     * @param reader The struct.
     * @param type The record type.
     * @param <T> The record type.
     * @return The record.
     */
    @SuppressWarnings("unchecked")
    public static <T> T read(CapnpStruct.Reader reader, Type type)
    {
        return (T) bind(type, reader.schema()).read(reader);
    }

    /**
     * Returns the mapping of one field to a Java type, for values that are not records, such as a method's result.
     *
     * @param type The Java type.
     * @param field The field.
     * @return The mapping.
     * @throws IllegalStateException If the type does not match the field.
     */
    public static FieldMapping field(Type type, FieldSchema field)
    {
        synchronized(BINDING_LOCK)
        {
            Map<Key, Binding> pending = new HashMap<>();
            Converter converter = CapnpConverters.converter(type, field, field.toString(), pending);
            BINDINGS.putAll(pending);
            return new FieldMapping(field, converter);
        }
    }

    public static final class FieldMapping
    {
        private final FieldSchema field;
        private final Converter converter;

        private FieldMapping(FieldSchema field, Converter converter)
        {
            this.field = field;
            this.converter = converter;
        }

        /**
         * Returns the mapped field.
         *
         * @return The field.
         */
        public FieldSchema field()
        {
            return this.field;
        }

        /**
         * Writes a value into the field.
         *
         * @param builder The struct.
         * @param value The value; null leaves the field unset.
         */
        public void write(CapnpStruct.Builder builder, Object value)
        {
            if(value != null)
            {
                this.converter.write(builder, this.field, value);
            }
        }

        /**
         * Reads the field's value.
         *
         * @param reader The struct.
         * @return The value, null if a pointer field is not set.
         */
        public Object read(CapnpStruct.Reader reader)
        {
            return reader.has(this.field) ? this.converter.read(reader, this.field) : null;
        }
    }

    /**
     * Writes a plain value (maps, lists, text, numbers, booleans, bytes or null) into a struct {@code Value}.
     *
     * @param value The value; typed values are first reduced to their plain form.
     * @param builder The struct.
     */
    public static void writeValue(Object value, CapnpStruct.Builder builder)
    {
        PlainValues.INSTANCE.write(value, builder);
    }

    /**
     * Reads a plain value from a struct {@code Value}.
     *
     * @param reader The struct.
     * @return The value.
     */
    public static Object readValue(CapnpStruct.Reader reader)
    {
        return PlainValues.INSTANCE.read(reader);
    }

    private static final class PlainValues
    {
        private static final PlainValueConverter INSTANCE = new PlainValueConverter(CapnpSchema.get().struct("core.capnp:Value"), "core.capnp:Value");
    }

    /**
     * Binds a record type to its corresponding struct, initializing and resolving the binding if necessary.
     * If a binding for the provided key already exists, it will be reused. Otherwise, a new binding
     * is created, resolved, and stored in the pending map.
     *
     * @param key The key representing the record type and associated struct information.
     * @param pending A map of keys to bindings, used to manage in-progress or initialized bindings.
     * @return The binding associated with the given key.
     * @throws IllegalStateException If the record type represented by the key is not a record class.
     */
    static Binding bind(Key key, Map<Key, Binding> pending)
    {
        Binding existing = BINDINGS.get(key);
        if(existing == null)
        {
            existing = pending.get(key);
        }

        if(existing != null)
        {
            return existing;
        }

        Class<?> raw = rawClass(key.type());
        if(!raw.isRecord())
        {
            throw new IllegalStateException(raw.getName() + " is not a record, so it has no struct " + key.struct());
        }

        Binding binding = new Binding(raw, key.struct());
        pending.put(key, binding);
        binding.resolve(resolver(key.type(), raw), pending);
        return binding;
    }

    public static final class Binding
    {
        private final Class<?> type;
        private final StructSchema struct;
        private final List<Component> components = new ArrayList<>();
        private MethodHandle constructor;

        private Binding(Class<?> type, StructSchema struct)
        {
            this.type = type;
            this.struct = struct;
        }

        /**
         * Returns the record's components, in declaration order.
         *
         * @return The components.
         */
        public List<Component> components()
        {
            return this.components;
        }

        /**
         * Returns the struct the record is bound to.
         *
         * @return The struct.
         */
        public StructSchema struct()
        {
            return this.struct;
        }

        /**
         * Writes a record into a struct.
         *
         * @param value The record.
         * @param builder The struct.
         */
        public void write(Object value, CapnpStruct.Builder builder)
        {
            for(Component component : this.components)
            {
                component.write(value, builder);
            }
        }

        /**
         * Reads a record from a struct.
         *
         * @param reader The struct.
         * @return The record.
         */
        public Object read(CapnpStruct.Reader reader)
        {
            Object[] values = new Object[this.components.size()];
            for(int i = 0; i < values.length; i++)
            {
                values[i] = this.components.get(i).read(reader);
            }

            return this.construct(values);
        }

        /**
         * Constructs the record, through its canonical constructor and so through its own checks.
         *
         * @param values The component values, in declaration order.
         * @return The record.
         */
        public Object construct(Object... values)
        {
            try
            {
                return (Object) this.constructor.invokeExact(values);
            }
            catch(RuntimeException | Error e)
            {
                throw e;
            }
            catch(Throwable e)
            {
                throw new IllegalArgumentException("Cannot construct " + this.type.getSimpleName(), e);
            }
        }

        /**
         * Resolves the record's components and their associated converters and fields based on the provided
         * type variable mappings and pending bindings. This method ensures that all fields in the
         * struct schema are correctly bound to components of the record and initializes the canonical constructor.
         *
         * @param variables A mapping of type variables to their resolved types. This is used to dereference type
         *                  variables in generic record components to their concrete types.
         * @param pending   A mapping of keys to bindings, representing bindings that are being resolved. This
         *                  allows for tracking of recursive or interconnected bindings during processing.
         * @throws IllegalStateException If a required field in the struct schema is not bound to any component,
         *                               if the canonical constructor cannot be accessed, or if any other inconsistency
         *                               is found during resolution.
         */
        private void resolve(Map<TypeVariable<?>, Type> variables, Map<Key, Binding> pending)
        {
            MethodHandles.Lookup lookup = lookup(this.type);
            RecordComponent[] recordComponents = this.type.getRecordComponents();
            Set<String> bound = new LinkedHashSet<>();
            Class<?>[] types = new Class<?>[recordComponents.length];
            for(int i = 0; i < recordComponents.length; i++)
            {
                RecordComponent recordComponent = recordComponents[i];
                types[i] = recordComponent.getType();
                if(recordComponent.isAnnotationPresent(ClientSide.class))
                {
                    if(this.struct.fields().containsKey(recordComponent.getName()) || types[i].isPrimitive())
                    {
                        throw new IllegalStateException(this.where(recordComponent) + " is decided by the client, so it has no field in " + this.struct + " and may be null");
                    }

                    this.components.add(new Component(recordComponent, null, null, accessor(lookup, recordComponent), null));
                    continue;
                }

                Type javaType = resolveType(recordComponent.getGenericType(), variables);
                boolean ownField = this.struct.fields().containsKey(recordComponent.getName());
                if(!ownField && CapnpConverters.isPlainValue(javaType) && javaType instanceof ParameterizedType parameterized && parameterized.getRawType() == List.class)
                {
                    // Items of one of several types travel as the struct's union of lists
                    String where = this.where(recordComponent);
                    UnionListConverter union = new UnionListConverter(this.struct, where, pending);
                    union.members.keySet().forEach(member -> bound.add(member.name()));
                    this.components.add(new Component(recordComponent, null, null, accessor(lookup, recordComponent), union));
                    continue;
                }

                FieldSchema field = this.field(recordComponent.getName(), recordComponent);
                FieldSchema presence = this.presence(recordComponent, field, javaType);
                bound.add(field.name());
                if(presence != null)
                {
                    bound.add(presence.name());
                }

                Converter converter = CapnpConverters.converter(javaType, field, this.where(recordComponent), pending);
                this.components.add(new Component(recordComponent, field, presence, accessor(lookup, recordComponent), converter));
            }

            for(FieldSchema field : this.struct.fields().values())
            {
                if(!bound.contains(field.name()) && !(field.type() == CapnpType.VOID && field.discriminant() >= 0))
                {
                    throw new IllegalStateException(this.struct + " field '" + field.name() + "' has no component in " + this.type.getName());
                }
            }

            try
            {
                this.constructor = lookup.findConstructor(this.type, MethodType.methodType(void.class, types))
                        .asSpreader(Object[].class, types.length)
                        .asType(MethodType.methodType(Object.class, Object[].class));
            }
            catch(ReflectiveOperationException e)
            {
                throw new IllegalStateException("Cannot access the canonical constructor of " + this.type.getName(), e);
            }
        }

        /**
         * Creates a method handle for a record component accessor method.
         * This enables the retrieval of the value of the specified record component.
         *
         * @param lookup The MethodHandles.Lookup instance used to obtain method handles.
         * @param component The record component whose accessor method is to be resolved.
         * @return A MethodHandle for the accessor method, adapted to a generic Object-returning signature.
         * @throws IllegalStateException If the accessor method cannot be accessed.
         */
        private MethodHandle accessor(MethodHandles.Lookup lookup, RecordComponent component)
        {
            try
            {
                MethodType erased = MethodType.methodType(Object.class, Object.class);
                return lookup.unreflect(component.getAccessor()).asType(erased);
            }
            catch(IllegalAccessException e)
            {
                throw new IllegalStateException("Cannot access " + this.where(component), e);
            }
        }

        /**
         * Retrieves the FieldSchema associated with the given name from the struct schema.
         * If no field is found with the specified name, an IllegalStateException is thrown.
         *
         * @param name The name of the field to retrieve.
         * @param component The record component associated with the field.
         * @return The FieldSchema corresponding to the specified name.
         * @throws IllegalStateException If the field with the given name is not found in the struct schema.
         */
        private FieldSchema field(String name, RecordComponent component)
        {
            FieldSchema field = this.struct.fields().get(name);
            if(field == null)
            {
                throw new IllegalStateException(this.where(component) + " has no field in " + this.struct);
            }

            return field;
        }

        /**
         * Determines the presence schema associated with a nullable field in the record's struct schema.
         * This is done by verifying if the field is nullable and ensuring a corresponding presence field
         * of type Bool exists in the struct schema.
         *
         * @param component The record component being analyzed.
         * @param field The field schema associated with the record component.
         * @param javaType The Java type of the record component.
         * @return The presence field schema if applicable, or null if the field does not require presence tracking.
         * @throws IllegalStateException If the field is nullable and the presence field is missing or of the wrong type.
         */
        private FieldSchema presence(RecordComponent component, FieldSchema field, Type javaType)
        {
            Class<?> raw = rawClass(javaType);
            boolean nullableData = field.type().isData() && !raw.isPrimitive();
            if(!nullableData || field.discriminant() >= 0)
            {
                return null;
            }

            String name = "has" + Character.toUpperCase(field.name().charAt(0)) + field.name().substring(1);
            FieldSchema presence = this.struct.fields().get(name);
            if(presence == null || presence.type() != CapnpType.BOOL)
            {
                throw new IllegalStateException(this.where(component) + " may be null, so " + this.struct +
                        " needs the Bool field '" + name + "'");
            }

            return presence;
        }

        private String where(RecordComponent component)
        {
            return this.type.getName() + "." + component.getName();
        }
    }

    public static final class Component
    {
        private final RecordComponent component;
        private final FieldSchema field;
        private final FieldSchema presence;
        private final MethodHandle accessor;
        private final Converter converter;

        /**
         * Constructs a Component instance representing a connection between a RecordComponent and its metadata,
         * accessor, and converter.
         *
         * @param component The record component associated with this instance.
         * @param field The schema definition of the field corresponding to the record component.
         * @param presence The schema definition of the presence flag for the field, if applicable.
         * @param accessor The MethodHandle used to access the value of the field from the record component.
         * @param converter The converter responsible for translating the field value to and from its serialized form,
         *                  null for a component the client decides ({@link ClientSide}).
         */
        private Component(RecordComponent component, FieldSchema field, FieldSchema presence, MethodHandle accessor, Converter converter)
        {
            this.component = component;
            this.field = field;
            this.presence = presence;
            this.accessor = accessor;
            this.converter = converter;
        }

        /**
         * Returns the record component.
         *
         * @return The component.
         */
        public RecordComponent component()
        {
            return this.component;
        }

        /**
         * Returns the component's field.
         *
         * @return The field.
         */
        public FieldSchema field()
        {
            return this.field;
        }

        /**
         * Reads the component's value from a struct.
         *
         * @param reader The struct.
         * @return The value, null if the field is not set.
         */
        public Object read(CapnpStruct.Reader reader)
        {
            if(this.field == null)
            {
                return this.converter == null ? null : this.converter.read(reader, null);
            }

            if(this.presence != null ? !reader.getBool(this.presence) : !reader.has(this.field))
            {
                return this.component.getType().isPrimitive() ? this.converter.read(reader, this.field) : null;
            }

            return this.converter.read(reader, this.field);
        }

        /**
         * Writes the value of the specified record field into the given Cap'n Proto builder.
         * If the value exists and is not null, it writes the value using the associated converter.
         * Optionally sets a presence flag in the builder if such a field is defined.
         *
         * @param record The record instance containing the value to write.
         * @param builder The Cap'n Proto builder where the record's value is written.
         * @throws IllegalStateException If the value cannot be extracted from the record.
         */
        private void write(Object record, CapnpStruct.Builder builder)
        {
            if(this.converter == null)
            {
                return;
            }

            Object value;
            try
            {
                value = (Object) this.accessor.invokeExact(record);
            }
            catch(Throwable e)
            {
                throw new IllegalStateException("Cannot read " + this.component, e);
            }

            if(value == null)
            {
                return;
            }

            this.converter.write(builder, this.field, value);
            if(this.presence != null)
            {
                builder.setBool(this.presence, true);
            }
        }
    }

    /**
     * Creates a {@link MethodHandles.Lookup} instance for accessing private members of the specified class.
     *
     * @param type The {@link Class} object representing the type for which private members should be accessed.
     * @return A {@link MethodHandles.Lookup} instance capable of accessing private members of the class.
     * @throws IllegalStateException If the lookup cannot be created due to access restrictions.
     */
    private static MethodHandles.Lookup lookup(Class<?> type)
    {
        try
        {
            return MethodHandles.privateLookupIn(type, MethodHandles.lookup());
        }
        catch(IllegalAccessException e)
        {
            throw new IllegalStateException("Cannot access " + type.getName(), e);
        }
    }

    /**
     * Resolves the raw class of a given {@link Type}.
     * This method determines the raw class by examining the type and processing it based on its subtype, such as
     * {@code Class}, {@code ParameterizedType}, {@code GenericArrayType}, {@code WildcardType}, or {@code TypeVariable}.
     * If the type is unsupported, an {@link IllegalArgumentException} is thrown.
     *
     * @param type The {@link Type} to resolve. Can be a class, parameterized type, generic array type, wildcard type, or type variable.
     * @return The raw {@link Class} object corresponding to the provided type.
     * @throws IllegalArgumentException If the type is unsupported.
     */
    static Class<?> rawClass(Type type)
    {
        return switch(type)
        {
            case Class<?> cls -> cls;
            case ParameterizedType parameterized -> (Class<?>) parameterized.getRawType();
            case GenericArrayType array -> rawClass(array.getGenericComponentType()).arrayType();
            case WildcardType wildcard -> rawClass(wildcard.getUpperBounds()[0]);
            case TypeVariable<?> variable -> rawClass(variable.getBounds()[0]);
            default -> throw new IllegalArgumentException("Unsupported type " + type);
        };
    }

    /**
     * Resolves the mapping of type variables to actual types for a parameterized {@link Type}.
     * This method examines the provided type and its associated raw class, extracting the type variables
     * and their corresponding actual type arguments if the type is a {@link ParameterizedType}.
     *
     * @param type The {@link Type} to resolve. Can be a parameterized type or any other type.
     * @param raw The raw class associated with the provided type, used to extract type parameters.
     * @return A map that associates {@link TypeVariable} instances to their respective actual types.
     */
    private static Map<TypeVariable<?>, Type> resolver(Type type, Class<?> raw)
    {
        Map<TypeVariable<?>, Type> variables = new HashMap<>();
        if(type instanceof ParameterizedType parameterized)
        {
            TypeVariable<?>[] parameters = raw.getTypeParameters();
            Type[] arguments = parameterized.getActualTypeArguments();
            for(int i = 0; i < parameters.length; i++)
            {
                variables.put(parameters[i], arguments[i]);
            }
        }

        return variables;
    }

    /**
     * Resolves a type by replacing type variables with their mapped actual types.
     * Wildcard types are resolved to their first upper bound, and parameterized type
     * arguments are resolved recursively. Unmapped type variables are resolved to
     * their raw bound class.
     *
     * @param type The type to resolve.
     * @param variables The mapping of type variables to actual types.
     * @return The resolved type.
     */
    private static Type resolveType(Type type, Map<TypeVariable<?>, Type> variables)
    {
        return switch(type)
        {
            case TypeVariable<?> variable -> variables.getOrDefault(variable, rawClass(variable));
            case WildcardType wildcard -> resolveType(wildcard.getUpperBounds()[0], variables);
            case ParameterizedType parameterized ->
            {
                Type[] arguments = parameterized.getActualTypeArguments().clone();
                for(int i = 0; i < arguments.length; i++)
                {
                    arguments[i] = resolveType(arguments[i], variables);
                }

                yield new Parameterized((Class<?>) parameterized.getRawType(), arguments, parameterized.getOwnerType());
            }
            default -> type;
        };
    }

    /**
     * A generic type with its variables resolved. It equals the JDK's own parameterized types with the same raw type,
     * arguments and owner, so bindings are shared whichever way a type was reached.
     *
     * @param raw The raw type.
     * @param arguments The type arguments.
     * @param owner The owner type, may be null.
     */
    private record Parameterized(Class<?> raw, Type[] arguments, Type owner) implements ParameterizedType
    {
        @Override
        public Type[] getActualTypeArguments()
        {
            return this.arguments.clone();
        }

        @Override
        public Type getRawType()
        {
            return this.raw;
        }

        @Override
        public Type getOwnerType()
        {
            return this.owner;
        }

        @Override
        public boolean equals(Object other)
        {
            return other instanceof ParameterizedType that && this.raw.equals(that.getRawType()) &&
                    Objects.equals(this.owner, that.getOwnerType()) &&
                    Arrays.equals(this.arguments, that.getActualTypeArguments());
        }

        @Override
        public int hashCode()
        {
            return Arrays.hashCode(this.arguments) ^ Objects.hashCode(this.owner) ^ this.raw.hashCode();
        }

        @Override
        public String toString()
        {
            return this.raw.getName() + Arrays.toString(this.arguments).replace('[', '<').replace(']', '>');
        }
    }

    /**
     * A record type and the struct it is bound to.
     *
     * @param type The record type.
     * @param struct The struct.
     */
    record Key(Type type, StructSchema struct)
    {
    }
}
