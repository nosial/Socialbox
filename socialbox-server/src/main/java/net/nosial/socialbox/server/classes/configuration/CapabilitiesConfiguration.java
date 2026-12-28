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

package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Plugins;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.classes.Configuration;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The {@code capabilities} section, which sets the function sets this server runs. The core is always on. A function
 * set that is off has its methods unknown to the dispatcher and is left out of the server information, so a server
 * can run only boards for users of other servers, or only files and the inbox for its own accounts. A function set the server
 * leaves to plugins ({@link #PLUGIN_SETS}) is on only while a plugin provides its methods.
 *
 * @param enabled The function sets the configuration turns on, the core included.
 */
public record CapabilitiesConfiguration(Set<FunctionSet> enabled)
{
    /**
     * The function sets the server implements nothing of.
     */
    public static final Set<FunctionSet> PLUGIN_SETS = Set.of(FunctionSet.REPORTS);

    /**
     * Loads the section. {@code capabilities.enabled} lists function sets by name (such as
     * {@code files}, {@code inbox}, {@code boards} or {@code chats}), or holds {@code all}.
     *
     * @return The section.
     */
    public static CapabilitiesConfiguration load()
    {
        Set<FunctionSet> enabled = EnumSet.of(FunctionSet.CORE);
        for(String name : Configuration.getList("capabilities.enabled"))
        {
            if(name.equalsIgnoreCase("all"))
            {
                enabled.addAll(EnumSet.complementOf(EnumSet.of(FunctionSet.UNKNOWN)));
                continue;
            }

            enabled.add(Arrays.stream(FunctionSet.values()).filter(set -> set != FunctionSet.UNKNOWN && set.getName().equalsIgnoreCase(name)).findFirst()
                    .orElseThrow(() -> new IllegalStateException("capabilities.enabled names '" + name + "', which is not a function set")));
        }

        if(enabled.contains(FunctionSet.INBOX) || enabled.contains(FunctionSet.BOARDS) || enabled.contains(FunctionSet.CHATS))
        {
            enabled.add(FunctionSet.FILES);
        }

        // Calls live in direct chats, group chats and boards, so p2p runs only beside one of them
        if(!enabled.contains(FunctionSet.CHATS) && !enabled.contains(FunctionSet.BOARDS))
        {
            enabled.remove(FunctionSet.P2P);
        }

        return new CapabilitiesConfiguration(Collections.unmodifiableSet(enabled));
    }

    /**
     * Returns whether a function set is on.
     *
     * @param set The function set.
     * @return True if this server runs it.
     */
    public boolean isEnabled(FunctionSet set)
    {
        return this.enabled.contains(set) && (!PLUGIN_SETS.contains(set) || Plugins.getMethods().stream().anyMatch(method -> method.getFunctionSet() == set));
    }

    /**
     * Returns the function sets this server runs, in registry order.
     *
     * @return The function sets.
     */
    public List<FunctionSet> asList()
    {
        return this.enabled.stream().filter(this::isEnabled).toList();
    }

    /**
     * Returns the function sets this server lists in its signed server information. That is every one it runs but
     * management, which it advertises only to its administrators (sessionsListMethods).
     *
     * @return The function sets, in registry order.
     */
    public List<FunctionSet> advertised()
    {
        return this.asList().stream().filter(set -> set != FunctionSet.MANAGEMENT).toList();
    }
}
