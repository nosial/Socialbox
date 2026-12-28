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

package net.nosial.socialbox.classes.rpc;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.encoding.capnp.CapnpMapper;
import net.nosial.socialbox.classes.encoding.capnp.CapnpSchema;
import net.nosial.socialbox.classes.encoding.capnp.CapnpStruct;
import net.nosial.socialbox.classes.encoding.capnp.FieldSchema;
import net.nosial.socialbox.classes.encoding.capnp.StructSchema;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.CodedEnumInterface;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import org.capnproto.AnyPointer;

import java.lang.invoke.MethodType;
import java.lang.reflect.Array;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class RpcMethods
{
    public static final long SESSION_INTERFACE = 0xb5a0c0de00000100L;
    public static final long LISTENER_INTERFACE = 0xb5a0c0de00000101L;
    private static final long INTERFACE_BASE = 0xb5a0c0de00000000L;
    private static final String PARAMETERS_PACKAGE = "net.nosial.socialbox.objects.methods.";

    private static final Map<StandardMethod, Entry> TABLE = new EnumMap<>(StandardMethod.class);
    private static final Map<Key, StandardMethod> BY_ORDINAL = new HashMap<>();

    static
    {
        Map<FunctionSet, Integer> ordinals = new EnumMap<>(FunctionSet.class);
        for(StandardMethod method : StandardMethod.values())
        {
            FunctionSet set = method.getFunctionSet();
            int ordinal = ordinals.merge(set, 1, Integer::sum) - 1;
            Entry entry = bind(method, interfaceOf(set), ordinal);
            TABLE.put(method, entry);
            BY_ORDINAL.put(new Key(entry.interfaceId(), ordinal), method);
        }
    }

    /**
     * A method's place in its function set's interface and its bound contract.
     *
     * @param method The method.
     * @param interfaceId The interface id.
     * @param ordinal The method's ordinal in the interface.
     * @param parameterType The method's parameter record type.
     * @param parameters The parameter record bound to its parameters struct.
     * @param result The method's result bound to the {@code result} field of its results struct.
     * @param error The {@code error} field of its results struct, which holds the error of a failed call.
     */
    public record Entry(StandardMethod method, long interfaceId, int ordinal, Class<? extends Record> parameterType,
                        CapnpMapper.Binding parameters, CapnpMapper.FieldMapping result, FieldSchema error)
    {
    }

    /**
     * Returns the interface id of a function set.
     *
     * @param functionSet The function set.
     * @return The interface id.
     */
    public static long interfaceOf(FunctionSet functionSet)
    {
        if(functionSet == null || functionSet == FunctionSet.UNKNOWN)
        {
            throw new IllegalArgumentException("Unknown function set " + functionSet);
        }

        return INTERFACE_BASE | (functionSet.getIndex() + 1);
    }

    /**
     * Returns the interface entry of a method.
     *
     * @param method The method.
     * @return The entry.
     */
    public static Entry entry(StandardMethod method)
    {
        return TABLE.get(method);
    }

    /**
     * Returns the method at an interface and ordinal.
     *
     * @param interfaceId The interface id.
     * @param ordinal The ordinal.
     * @return The method, or null if there is none.
     */
    public static StandardMethod method(long interfaceId, int ordinal)
    {
        return BY_ORDINAL.get(new Key(interfaceId, ordinal));
    }

    /**
     * Returns the parameter record class of a method.
     *
     * @param method The method.
     * @return The record class.
     */
    public static Class<? extends Record> parameterClass(StandardMethod method)
    {
        String className = PARAMETERS_PACKAGE + capitalize(method.getFunctionSet().getName()) + "Methods$" +
                capitalize(method.getName());
        try
        {
            return Class.forName(className).asSubclass(Record.class);
        }
        catch(ClassNotFoundException | ClassCastException e)
        {
            throw new IllegalStateException(method + " has no parameter record " + className, e);
        }
    }

    /**
     * Builds a call's parameter record from a parameter map. Each value is converted to its component's type, and a
     * parameter group without {@link Param} (such as {@code PageQuery}) is filled from the same map.
     * shortcut: values go through {@link Codec#convert(Object, Type)} unless they already have their type; build
     * typed parameters directly if a client hot path shows up in a profile.
     *
     * @param method The method.
     * @param parameters The parameters by wire name, may be null.
     * @return The parameter record.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS for a parameter the method does not take, or a value that
     * is not of its parameter's type.
     */
    public static Record params(StandardMethod method, Map<String, Object> parameters)
    {
        Entry entry = TABLE.get(method);
        return fromMap(entry.parameterType(), entry.parameters(), parameters == null ? Map.of() : parameters);
    }

    /**
     * Writes a call's parameters.
     *
     * @param method The method.
     * @param parameters The parameter record, see {@link #params}.
     * @param content The call's params content.
     */
    public static void writeParams(StandardMethod method, Record parameters, AnyPointer.Builder content)
    {
        Entry entry = TABLE.get(method);
        entry.parameters().write(parameters, content.initAs(entry.parameters().struct().factory()));
    }

    /**
     * Writes a call's parameters from a parameter map, see {@link #params}.
     *
     * @param method The method.
     * @param parameters The parameters by wire name, may be null.
     * @param content The call's params content.
     */
    public static void writeParams(StandardMethod method, Map<String, Object> parameters, AnyPointer.Builder content)
    {
        writeParams(method, params(method, parameters), content);
    }

    /**
     * Reads a method's result.
     *
     * @param method The method.
     * @param content The return's results content.
     * @return The result.
     * @throws SocialboxException The method's error, if the call failed.
     */
    public static Object readResults(StandardMethod method, AnyPointer.Reader content)
    {
        Entry entry = TABLE.get(method);
        CapnpStruct.Reader results = content.getAs(resultsStruct(entry).factory());
        if(results.has(entry.error()))
        {
            throw readError(results.getStruct(entry.error()));
        }

        return entry.result().read(results);
    }

    /**
     * Writes a method's error as its results, with the error's code, message and data. Anything but a
     * {@link SocialboxException} is written as an internal error, without its message.
     *
     * @param method The method.
     * @param error The error.
     * @param content The return's results content.
     */
    public static void writeError(StandardMethod method, Throwable error, AnyPointer.Builder content)
    {
        Entry entry = TABLE.get(method);
        SocialboxException failure = error instanceof SocialboxException e ? e :
                new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, "Internal server error");
        CapnpStruct.Builder record = content.initAs(resultsStruct(entry).factory()).initStruct(entry.error());
        StructSchema struct = entry.error().struct();
        record.setLong(struct.field("code"), failure.getError().getCode());
        record.setText(struct.field("message"), failure.getMessage() == null ? "" : failure.getMessage());
        if(failure.getData() != null)
        {
            CapnpMapper.writeValue(failure.getData(), record.initStruct(struct.field("data")));
        }
    }

    /**
     * Returns the writer of refused calls' errors as their results, for {@link RpcState#refuseAll}. A call of a method
     * this side does not know is refused with an RPC exception.
     *
     * @return The writer.
     */
    public static RpcState.ErrorResults errorResults()
    {
        return (interfaceId, methodId, error) ->
        {
            StandardMethod method = method(interfaceId, methodId);
            return method == null ? null : content -> writeError(method, error, content);
        };
    }

    /**
     * Reads an RPC error structure and converts it to a {@link SocialboxException}.
     *
     * @param error The error structure reader containing the code, message, and optional data.
     * @return The decoded exception, using {@link StandardError#UNKNOWN} when the error code is not recognized.
     */
    private static SocialboxException readError(CapnpStruct.Reader error)
    {
        StructSchema struct = error.schema();
        StandardError code = CodedEnumInterface.fromCode(StandardError.class, (int) error.getLong(struct.field("code")));
        CapnpStruct.Reader data = error.getStruct(struct.field("data"));
        String message = error.getText(struct.field("message"));
        return new SocialboxException(code == null ? StandardError.UNKNOWN : code, message == null ? "" : message,
                data == null ? null : CapnpMapper.readValue(data));
    }

    /**
     * Reads a call's parameters into the method's parameter record, checking each parameter's limits.
     *
     * @param method The method.
     * @param content The call's params content, may be null for a call without parameters.
     * @return The parameter record.
     * @throws net.nosial.socialbox.exceptions.SocialboxException With RPC_INVALID_ARGUMENTS if a parameter is invalid.
     */
    public static Record readParams(StandardMethod method, AnyPointer.Reader content)
    {
        Entry entry = TABLE.get(method);
        CapnpMapper.Binding binding = entry.parameters();
        List<CapnpMapper.Component> components = binding.components();
        Object[] values = new Object[components.size()];
        if(content != null && !content.isNull())
        {
            var reader = content.getAs(binding.struct().factory());
            for(int i = 0; i < values.length; i++)
            {
                CapnpMapper.Component component = components.get(i);
                Param param = component.component().getAnnotation(Param.class);
                String name = param == null ? component.component().getName() : param.value();
                values[i] = ParameterBinder.read(entry.parameterType(), name, () -> component.read(reader));
            }
        }

        return ParameterBinder.construct(entry.parameterType(), values);
    }

    /**
     * Writes a method's result.
     *
     * @param method The method.
     * @param result The result.
     * @param content The return's results content.
     */
    public static void writeResults(StandardMethod method, Object result, AnyPointer.Builder content)
    {
        Entry entry = TABLE.get(method);
        entry.result().write(content.initAs(resultsStruct(entry).factory()), result);
    }

    /**
     * Binds a standard method to its RPC interface metadata and Cap'n Proto parameter and result schemas.
     *
     * @param method The method to bind.
     * @param interfaceId The id of the interface that contains the method.
     * @param ordinal The method's ordinal in the interface.
     * @return The bound method entry.
     */
    private static Entry bind(StandardMethod method, long interfaceId, int ordinal)
    {
        Class<? extends Record> type = parameterClass(method);
        String prefix = "objects/methods/" + method.getFunctionSet().getName() + ".capnp:" + capitalize(method.getName());
        StructSchema parameters = CapnpSchema.get().struct(prefix + "Parameters");
        StructSchema results = CapnpSchema.get().struct(prefix + "Results");
        return new Entry(method, interfaceId, ordinal, type, CapnpMapper.bind(type, parameters),
                CapnpMapper.field(resultType(type), results.field("result")), results.field("error"));
    }

    /**
     * Returns the struct schema that owns the result field of an entry.
     *
     * @param entry The interface entry.
     * @return The result struct schema.
     */
    private static StructSchema resultsStruct(Entry entry)
    {
        return entry.result().field().owner();
    }

    /**
     * Returns the RPC method result type declared by a parameter record type through its
     * MethodParametersInterface implementation.
     *
     * @param type The parameter record type.
     * @return The declared method result type.
     * @throws IllegalStateException If the type does not implement MethodParametersInterface.
     */
    private static Type resultType(Class<?> type)
    {
        for(Type implemented : type.getGenericInterfaces())
        {
            if(implemented instanceof ParameterizedType parameterized &&
                    parameterized.getRawType() == MethodParametersInterface.class)
            {
                return parameterized.getActualTypeArguments()[0];
            }
        }

        throw new IllegalStateException(type.getName() + " does not implement MethodParametersInterface");
    }

    /**
     * Builds a parameter record from a parameter map, refusing what the method cannot take.
     *
     * @param type The parameter record type.
     * @param binding The record's binding.
     * @param parameters The parameters by wire name.
     * @return The record.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS for a parameter the method does not take, or a value that
     * is not of its parameter's type.
     */
    private static Record fromMap(Class<? extends Record> type, CapnpMapper.Binding binding, Map<String, Object> parameters)
    {
        Set<String> taken = new HashSet<>();
        Record record = fromMap(type, binding, parameters, taken);
        for(Map.Entry<String, Object> parameter : parameters.entrySet())
        {
            if(parameter.getValue() != null && !taken.contains(parameter.getKey()))
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS,
                        String.format("Unknown parameter '%s'", parameter.getKey()));
            }
        }

        return record;
    }

    private static Record fromMap(Class<? extends Record> type, CapnpMapper.Binding binding, Map<String, Object> parameters,
                                  Set<String> taken)
    {
        RecordComponent[] components = type.getRecordComponents();
        Object[] values = new Object[components.length];
        for(int i = 0; i < components.length; i++)
        {
            RecordComponent component = components[i];
            Param param = component.getAnnotation(Param.class);
            if(param == null && component.getType().isRecord())
            {
                Class<? extends Record> group = component.getType().asSubclass(Record.class);
                values[i] = fromMap(group, CapnpMapper.bind(group), parameters, taken);
                continue;
            }

            String name = param == null ? component.getName() : param.value();
            taken.add(name);
            Object value = parameters.get(name);
            Type target = component.getGenericType();
            if(value == null)
            {
                // A primitive the caller left out is sent as zero, which the server reads like any other value
                values[i] = component.getType().isPrimitive() ? Array.get(Array.newInstance(component.getType(), 1), 0)
                        : null;
            }
            else if(target instanceof Class<?> cls && MethodType.methodType(cls).wrap().returnType().isInstance(value))
            {
                values[i] = value;
            }
            else
            {
                try
                {
                    values[i] = Codec.convert(value, target);
                }
                catch(RuntimeException e)
                {
                    throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS,
                            String.format("Invalid value for parameter '%s'", name));
                }
            }
        }

        try
        {
            return (Record) binding.construct(values);
        }
        catch(IllegalArgumentException e)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Invalid parameters: " + e.getMessage());
        }
    }

    /**
     * Upper-cases the first letter of a name, turning a method or function set name into its type name part.
     *
     * @param name The name.
     * @return The capitalized name.
     */
    private static String capitalize(String name)
    {
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /**
     * An interface and a method ordinal.
     *
     * @param interfaceId The interface id.
     * @param ordinal The ordinal.
     */
    private record Key(long interfaceId, int ordinal)
    {
    }
}
