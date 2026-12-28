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

package net.nosial.socialbox.server.enums;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public enum SettingType
{
    NUMBER("a whole number"),
    DECIMAL("a number"),
    TIME("a time such as 500ms, 30s, 10m, 12h or 7d"),
    SIZE("a size such as 64KB, 256MB or 4GB"),
    BOOLEAN("true or false"),
    LIST("a list"),
    TEXT("a single value");

    private static final Pattern UNIT = Pattern.compile("(\\d+)\\s*([a-z]+)");
    private final String description;

    SettingType(String description)
    {
        this.description = description;
    }

    /**
     * Returns the type of a setting from the way its default is written.
     *
     * @param value The default.
     * @return The type.
     */
    public static SettingType of(Object value)
    {
        return switch(value)
        {
            case Boolean ignored -> BOOLEAN;
            case Double ignored -> DECIMAL;
            case Number ignored -> NUMBER;
            case Collection<?> ignored -> LIST;
            default ->
            {
                Matcher matcher = UNIT.matcher(String.valueOf(value).toLowerCase(Locale.ROOT));
                yield !matcher.matches() ? TEXT : TIME.unit(matcher.group(2)) > 0 ? TIME : SIZE.unit(matcher.group(2)) > 0 ? SIZE : TEXT;
            }
        };
    }

    /**
     * Reads a value as this type.
     *
     * @param value The value of the file or the environment.
     * @return A Long, Double, Boolean, list of strings or string.
     * @throws IllegalArgumentException If the value is no such value; the message says what is expected.
     */
    public Object parse(Object value)
    {
        if(this == LIST)
        {
            List<?> entries = value instanceof Collection<?> list ? List.copyOf(list) : Arrays.asList(String.valueOf(value).split(","));
            if(entries.stream().anyMatch(Collection.class::isInstance))
            {
                throw this.unexpected();
            }

            return entries.stream().map(entry -> String.valueOf(entry).strip()).filter(entry -> !entry.isEmpty()).toList();
        }

        if(value instanceof Collection<?>)
        {
            throw this.unexpected();
        }

        String text = String.valueOf(value).strip();
        try
        {
            return switch(this)
            {
                case NUMBER -> Long.parseLong(text);
                case DECIMAL -> decimal(text);
                case TIME, SIZE -> this.amount(text.toLowerCase(Locale.ROOT));
                case BOOLEAN -> switch(text.toLowerCase(Locale.ROOT))
                {
                    case "true", "1", "yes", "on" -> true;
                    case "false", "0", "no", "off" -> false;
                    default -> throw this.unexpected();
                };
                default -> text;
            };
        }
        catch(NumberFormatException | ArithmeticException e)
        {
            throw this.unexpected();
        }
    }

    /**
     * Writes a time or a size with the largest unit that divides it, and any other number as it is.
     *
     * @param value The value.
     * @return The text.
     */
    public String format(long value)
    {
        String[] units = switch(this)
        {
            case TIME -> new String[]{"d", "h", "m", "s", "ms"};
            case SIZE -> new String[]{"TB", "GB", "MB", "KB", "B"};
            default -> new String[0];
        };
        for(String unit : units)
        {
            long factor = this.unit(unit.toLowerCase(Locale.ROOT));
            if(value != 0 && value % factor == 0 || factor == 1)
            {
                return value / factor + unit;
            }
        }

        return Long.toString(value);
    }

    /**
     * Returns the description of what is expected.
     *
     * @return The description.
     */
    private long amount(String text)
    {
        Matcher matcher = UNIT.matcher(text);
        if(!matcher.matches())
        {
            long plain = Long.parseLong(text);
            if(plain < 0)
            {
                throw this.unexpected();
            }

            return plain;
        }

        long unit = this.unit(matcher.group(2));
        if(unit == 0)
        {
            throw this.unexpected();
        }

        return Math.multiplyExact(Long.parseLong(matcher.group(1)), unit);
    }

    /**
     * Returns the unit's factor in milliseconds or bytes.
     *
     * @param unit The unit.
     * @return The factor, or 0 if unknown.
     */
    private long unit(String unit)
    {
        return switch(this)
        {
            case TIME -> switch(unit)
            {
                case "ms" -> 1L;
                case "s" -> 1_000L;
                case "m" -> 60_000L;
                case "h" -> 3_600_000L;
                case "d" -> 86_400_000L;
                default -> 0L;
            };
            case SIZE -> switch(unit)
            {
                case "b" -> 1L;
                case "kb" -> 1L << 10;
                case "mb" -> 1L << 20;
                case "gb" -> 1L << 30;
                case "tb" -> 1L << 40;
                default -> 0L;
            };
            default -> 0L;
        };
    }

    /**
     * Parses a decimal number and checks it is finite.
     *
     * @param text The text.
     * @return The number.
     * @throws NumberFormatException If the text is not a number or not finite.
     */
    private static double decimal(String text)
    {
        double value = Double.parseDouble(text);
        if(!Double.isFinite(value))
        {
            throw new NumberFormatException(text);
        }

        return value;
    }

    /**
     * Returns an exception for when a value is not of this type.
     *
     * @return The exception.
     */
    private IllegalArgumentException unexpected()
    {
        return new IllegalArgumentException("must be " + this.description);
    }
}
