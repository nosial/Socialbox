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

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.annotations.Param;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.function.Supplier;

public final class ParameterBinder
{
    /**
     * Reads one parameter from a call, turning a malformed value into an invalid-arguments error that names it.
     *
     * @param type The parameter record type.
     * @param name The parameter's wire name.
     * @param reader Reads the value from the call, null when absent.
     * @param <T> The value type.
     * @return The value, or null if absent.
     * @throws SocialboxException If the value is malformed.
     */
    public static <T> T read(Class<? extends Record> type, String name, Supplier<T> reader)
    {
        try
        {
            return reader.get();
        }
        catch(SocialboxException e)
        {
            throw e;
        }
        catch(RuntimeException e)
        {
            SocialboxException cause = findCause(e);
            if(cause != null)
            {
                throw new SocialboxException(cause.getError(), String.format("Invalid parameter '%s': %s", name, cause.getMessage()));
            }

            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, String.format("Invalid value for parameter '%s'", name));
        }
    }

    /**
     * Builds a parameter record from the values read from a call, checking that required parameters are present and
     * that each value stays within its {@link Param} limits.
     *
     * @param type The parameter record type.
     * @param values The values in component order, null where absent.
     * @param <P> The parameter record type.
     * @return The parameters.
     * @throws SocialboxException If a parameter is missing, out of its limits or rejected by the record.
     */
    public static <P extends Record> P construct(Class<P> type, Object... values)
    {
        RecordComponent[] components = type.getRecordComponents();
        for(int i = 0; i < components.length; i++)
        {
            RecordComponent component = components[i];
            Param param = component.getAnnotation(Param.class);
            if(param == null && component.getType().isRecord())
            {
                // A shared parameter group (PageQuery) is built again through its own checks, empty when it is absent
                values[i] = constructGroup(component.getType().asSubclass(Record.class), (Record) values[i]);
                continue;
            }

            String name = param == null ? component.getName() : param.value();
            if(values[i] == null)
            {
                if(param == null || param.required())
                {
                    throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, String.format("Missing required parameter '%s'", name));
                }

                continue;
            }

            if(param != null)
            {
                checkLimits(param, name, values[i]);
            }
        }

        try
        {
            Class<?>[] types = Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new);
            Constructor<P> constructor = type.getDeclaredConstructor(types);
            constructor.setAccessible(true);
            return constructor.newInstance(values);
        }
        catch(InvocationTargetException e)
        {
            if(e.getCause() instanceof SocialboxException socialboxException)
            {
                throw socialboxException;
            }

            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Invalid parameters");
        }
        catch(ReflectiveOperationException e)
        {
            throw new IllegalStateException("Cannot construct parameters of type " + type.getName(), e);
        }
    }

    /**
     * Builds a nested parameter group record, copying component values from an existing group when present and
     * constructing an empty checked group when absent.
     *
     * @param type The parameter group record type.
     * @param group The existing group values, or null if the group is absent.
     * @return The constructed parameter group record.
     * @throws IllegalStateException If a component value cannot be read from the existing group.
     */
    private static Record constructGroup(Class<? extends Record> type, Record group)
    {
        RecordComponent[] components = type.getRecordComponents();
        Object[] values = new Object[components.length];
        if(group != null)
        {
            for(int i = 0; i < components.length; i++)
            {
                try
                {
                    values[i] = components[i].getAccessor().invoke(group);
                }
                catch(ReflectiveOperationException e)
                {
                    throw new IllegalStateException("Cannot read " + type.getName() + "." + components[i].getName(), e);
                }
            }
        }

        return construct(type, values);
    }

    /**
     * Checks whether a parameter value satisfies the length, item count, and numeric range limits declared by its
     * {@link Param} annotation.
     *
     * @param param The parameter metadata that declares the accepted limits.
     * @param name The parameter name used in error messages.
     * @param value The value to validate.
     * @throws SocialboxException If the value exceeds the configured maximum length, exceeds the configured maximum item
     * count, or is a number outside the configured range.
     */
    private static void checkLimits(Param param, String name, Object value)
    {
        int length = switch(value)
        {
            case CharSequence text -> text.length();
            case byte[] bytes -> bytes.length;
            default -> -1;
        };

        if(param.maxLength() >= 0 && length > param.maxLength())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, String.format("Parameter '%s' is longer than %d", name, param.maxLength()));
        }

        int items = switch(value)
        {
            case Collection<?> collection -> collection.size();
            case Map<?, ?> map -> map.size();
            default -> -1;
        };

        if(param.maxItems() >= 0 && items > param.maxItems())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, String.format("Parameter '%s' has more than %d items", name, param.maxItems()));
        }

        if(value instanceof Number number && (number.longValue() < param.min() || number.longValue() > param.max()))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, String.format("Parameter '%s' must be between %d and %d", name, param.min(),
                    param.max()));
        }
    }

    /**
     * Finds a Socialbox exception in a cause chain, e.g. an invalid address raised while converting a parameter.
     *
     * @param throwable The throwable.
     * @return The Socialbox exception, or null.
     */
    private static SocialboxException findCause(Throwable throwable)
    {
        for(Throwable cause = throwable; cause != null; cause = cause.getCause())
        {
            if(cause instanceof SocialboxException socialboxException)
            {
                return socialboxException;
            }
        }

        return null;
    }
}
