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

package net.nosial.socialbox.server.objects;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The arguments of a command.
 *
 * @param value The one plain argument.
 * @param options The options that take a value, by name.
 * @param flags The options given without one.
 */
public record CliArguments(String value, Map<String, String> options, Set<String> flags)
{
    /**
     * Reads a command's arguments, which are one plain argument and any of its options in any order.
     *
     * @param arguments The arguments after the command.
     * @param name What the plain argument is, for the error when it is missing.
     * @param options The options that take a value.
     * @param flags The options that take none.
     * @return The arguments.
     * @throws IllegalArgumentException If one is unknown, repeated or missing.
     */
    public static CliArguments parse(List<String> arguments, String name, Set<String> options, Set<String> flags)
    {
        List<String> plain = new ArrayList<>();
        Map<String, String> values = new HashMap<>();
        Set<String> given = new HashSet<>();
        for(int i = 0; i < arguments.size(); i++)
        {
            String argument = arguments.get(i);
            if(!argument.startsWith("--"))
            {
                plain.add(argument);
            }
            else if(flags.contains(argument))
            {
                given.add(argument);
            }
            else if(!options.contains(argument))
            {
                throw new IllegalArgumentException("Unknown option: " + argument);
            }
            else if(i + 1 == arguments.size() || arguments.get(i + 1).startsWith("--"))
            {
                throw new IllegalArgumentException(argument + " needs a value");
            }
            else if(values.put(argument, arguments.get(++i)) != null)
            {
                throw new IllegalArgumentException(argument + " is given twice");
            }
        }

        if(plain.size() != 1)
        {
            throw new IllegalArgumentException(plain.isEmpty() ? "Missing the " + name : "Unexpected argument: " + plain.get(1));
        }

        return new CliArguments(plain.getFirst(), Map.copyOf(values), Set.copyOf(given));
    }
}
