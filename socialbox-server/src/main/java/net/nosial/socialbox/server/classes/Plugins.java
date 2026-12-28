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

package net.nosial.socialbox.server.classes;

import java.util.Collections;
import java.util.Collection;
import net.nosial.socialbox.server.classes.rpc.MethodDefinition;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.enums.HttpRoute;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.server.classes.configuration.PluginsConfiguration;
import net.nosial.socialbox.server.interfaces.ChallengeCheckInterface;
import net.nosial.socialbox.server.interfaces.ChallengeProviderInterface;
import net.nosial.socialbox.server.interfaces.MethodHandlerInterface;
import net.nosial.socialbox.server.interfaces.PluginHttpHandlerInterface;
import net.nosial.socialbox.server.interfaces.PluginInterface;
import net.nosial.socialbox.server.interfaces.SessionFlagsHandlerInterface;
import net.nosial.socialbox.server.objects.AccountRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class Plugins
{
    private static final Logger log = LoggerFactory.getLogger(Plugins.class);
    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1,64}");
    private static final Set<String> RESERVED_NAMES = Set.of("directory", "enabled");
    private static final State EMPTY = new Builder().build(List.of());
    private static volatile State state = EMPTY;

    /**
     * Finds the plugin jars of the configured directory and loads the enabled plugins.
     *
     * @param configuration The {@code plugins} section.
     * @throws IllegalStateException Naming every problem, if the plugins cannot all be loaded.
     */
    public static void load(PluginsConfiguration configuration)
    {
        if(configuration.enabled().isEmpty())
        {
            return;
        }

        List<String> problems = new ArrayList<>();
        List<PluginInterface> discovered = discover(configuration.directory(), problems);
        if(!problems.isEmpty())
        {
            throw failure(problems);
        }

        load(discovered, configuration.enabled());
    }

    /**
     * Loads the enabled plugins of those found.
     *
     * @param discovered The plugins found.
     * @param enabled The names of the plugins to load, in order.
     * @throws IllegalStateException Naming every problem, if the plugins cannot all be loaded.
     */
    public static synchronized void load(List<PluginInterface> discovered, List<String> enabled)
    {
        List<String> problems = new ArrayList<>();
        Map<String, PluginInterface> byName = new LinkedHashMap<>();
        for(PluginInterface plugin : discovered)
        {
            String name = plugin.getName();
            if(name == null || !NAME.matcher(name).matches() || RESERVED_NAMES.contains(name))
            {
                problems.add(String.format("%s has an invalid name '%s'", plugin.getClass().getName(), name));
            }
            else if(byName.putIfAbsent(name, plugin) != null)
            {
                problems.add(String.format("%s and %s are both named %s", byName.get(name).getClass().getName(), plugin.getClass().getName(), name));
            }
        }

        Set<String> seen = new HashSet<>();
        for(String name : enabled)
        {
            if(!seen.add(name))
            {
                problems.add(String.format("%s is enabled twice", name));
            }
            else if(!byName.containsKey(name))
            {
                problems.add(String.format("%s is enabled but not installed", name));
            }
        }

        if(!problems.isEmpty())
        {
            throw failure(problems);
        }

        Builder builder = new Builder();
        List<PluginInterface> loaded = new ArrayList<>();
        for(String name : enabled)
        {
            PluginInterface plugin = byName.get(name);
            PluginRegistry registry = new PluginRegistry(name, builder);
            try
            {
                plugin.load(registry);
                loaded.add(plugin);
            }
            catch(RuntimeException | LinkageError e)
            {
                log.error("Plugin {} failed to load", name, e);
                builder.problems.add(String.format("%s failed to load: %s", name, e));
            }
            finally
            {
                registry.close();
            }
        }

        if(!builder.problems.isEmpty())
        {
            stopAll(loaded);
            throw failure(builder.problems);
        }

        state = builder.build(loaded);
        byName.keySet().stream().filter(name -> !seen.contains(name)).forEach(name -> log.info("Plugin {} is installed but not enabled", name));
        log.info("Loaded plugins: {}", String.join(", ", enabled));
    }

    /**
     * Stops the loaded plugins, last loaded first, and forgets them.
     */
    public static synchronized void stop()
    {
        State current = state;
        state = EMPTY;
        stopAll(current.plugins);
    }

    /**
     * Returns the handlers that run after a method's standard checks.
     *
     * @param method The method.
     * @return The handlers, in order; never modified by the caller.
     */
    public static MethodHandlerInterface[] getHandlers(StandardMethod method)
    {
        return state.checked[method.ordinal()];
    }

    /**
     * Returns the handlers that run before a method's standard checks.
     *
     * @param method The method.
     * @return The handlers, in order; never modified by the caller.
     */
    public static MethodHandlerInterface[] getUncheckedHandlers(StandardMethod method)
    {
        return state.unchecked[method.ordinal()];
    }

    /**
     * Returns a plugin's implementation of a method the server leaves to plugins.
     *
     * @param method The method.
     * @return The definition, or null if no plugin provides the method.
     */
    public static MethodDefinition getMethod(StandardMethod method)
    {
        return state.methods.get(method);
    }

    /**
     * Returns the implementations plugins provide.
     *
     * @return The definitions.
     */
    public static Collection<MethodDefinition> getMethods()
    {
        return state.methods.values();
    }

    /**
     * Returns the plugin's description of a flag's challenge.
     *
     * @param flag The flag.
     * @return The provider, or null if no plugin describes the flag.
     */
    public static ChallengeProviderInterface getChallengeProvider(SessionFlag flag)
    {
        return state.challenges.get(flag);
    }

    /**
     * Returns the plugin's checker of an extension challenge.
     *
     * @param flag The flag.
     * @return The checker, or null if no plugin checks the flag.
     */
    public static ChallengeCheckInterface getChallengeCheck(SessionFlag flag)
    {
        return state.checks.get(flag);
    }

    /**
     * Returns the HTTP handler of a plugin.
     *
     * @param plugin The plugin's name.
     * @return The handler, or null if the plugin has none or is not loaded.
     */
    public static PluginHttpHandlerInterface getHttpHandler(String plugin)
    {
        return state.http.get(plugin);
    }

    /**
     * Returns the HTTP handler of a root path a plugin claimed.
     *
     * @param root The path's first segment.
     * @return The handler, or null if no plugin claimed the path.
     */
    public static PluginHttpHandlerInterface getHttpRootHandler(String root)
    {
        return state.httpRoots.get(root);
    }

    /**
     * Returns whether a plugin may claim a root path, which the protocol's own paths and {@code /plugins} are not.
     */
    static boolean isClaimableRoot(String root)
    {
        String path = "/" + root;
        return NAME.matcher(root).matches() && !root.equals("plugins") && !path.equals(Protocol.WEBSOCKET_PATH) &&
                Stream.of(HttpRoute.values()).noneMatch(route -> route.getPath().equals(path));
    }

    /**
     * Lets the plugins change the flags of a local account's session as it is established.
     *
     * @param finish The client's finish.
     * @param account The account.
     * @param registering True if the session registers the account.
     * @param flags The flags, changed in place.
     */
    public static void applySessionFlags(ClientFinish finish, AccountRow account, boolean registering, Set<SessionFlag> flags)
    {
        for(SessionFlagsHandlerInterface handler : state.sessionFlags)
        {
            handler.apply(finish, account, registering, flags);
        }
    }

    /**
     * Finds the plugins of every jar in a directory, each jar with its own class loader.
     *
     * @param directory The directory; a missing one has no plugins.
     * @param problems Where unreadable jars and broken services are reported.
     * @return The plugins found.
     */
    static List<PluginInterface> discover(Path directory, List<String> problems)
    {
        List<PluginInterface> plugins = new ArrayList<>();
        if(!Files.isDirectory(directory))
        {
            problems.add(String.format("The plugin directory %s does not exist", directory));
            return plugins;
        }

        List<Path> jars;
        try(Stream<Path> files = Files.list(directory))
        {
            jars = files.filter(file -> file.getFileName().toString().endsWith(".jar") && Files.isRegularFile(file)).sorted().toList();
        }
        catch(IOException e)
        {
            problems.add(String.format("Cannot list the plugin directory %s: %s", directory, e.getMessage()));
            return plugins;
        }

        for(Path jar : jars)
        {
            try
            {
                // Never closed: the plugin's classes are used until the process exits
                URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, Plugins.class.getClassLoader());
                for(PluginInterface plugin : ServiceLoader.load(PluginInterface.class, loader))
                {
                    // A jar's loader also sees the services of the server's own class path, so each class counts once
                    if(plugins.stream().noneMatch(found -> found.getClass() == plugin.getClass()))
                    {
                        plugins.add(plugin);
                    }
                }
            }
            catch(IOException | ServiceConfigurationError | LinkageError e)
            {
                problems.add(String.format("Cannot load the plugins of %s: %s", jar.getFileName(), e.getMessage()));
            }
        }

        return plugins;
    }

    /**
     * Stops plugins, last first, logging their failures.
     *
     * @param plugins The plugins, in load order.
     */
    private static void stopAll(List<PluginInterface> plugins)
    {
        for(PluginInterface plugin : plugins.reversed())
        {
            try
            {
                plugin.stop();
            }
            catch(RuntimeException | LinkageError e)
            {
                log.error("Plugin {} failed to stop", plugin.getName(), e);
            }
        }
    }

    /**
     * Builds the error that stops the server from starting.
     *
     * @param problems The problems.
     * @return The error.
     */
    private static IllegalStateException failure(List<String> problems)
    {
        return new IllegalStateException("Cannot load the plugins:\n - " + String.join("\n - ", problems));
    }

    /**
     * The registrations of every plugin while they load.
     */
    static final class Builder
    {
        final List<MethodHandlerInterface>[] checked = newLists();
        final List<MethodHandlerInterface>[] unchecked = newLists();
        final Map<StandardMethod, MethodDefinition> methods = new EnumMap<>(StandardMethod.class);
        final List<SessionFlagsHandlerInterface> sessionFlags = new ArrayList<>();
        final Map<SessionFlag, ChallengeProviderInterface> challenges = new EnumMap<>(SessionFlag.class);
        final Map<SessionFlag, String> challengeOwners = new EnumMap<>(SessionFlag.class);
        final Map<SessionFlag, ChallengeCheckInterface> checks = new EnumMap<>(SessionFlag.class);
        final Map<String, PluginHttpHandlerInterface> http = new HashMap<>();
        final Map<String, PluginHttpHandlerInterface> httpRoots = new HashMap<>();
        final List<String> problems = new ArrayList<>();

        @SuppressWarnings("unchecked")
        private static List<MethodHandlerInterface>[] newLists()
        {
            List<MethodHandlerInterface>[] lists = new List[StandardMethod.values().length];
            for(int i = 0; i < lists.length; i++)
            {
                lists[i] = new ArrayList<>();
            }

            return lists;
        }

        private static MethodHandlerInterface[][] freeze(List<MethodHandlerInterface>[] lists)
        {
            MethodHandlerInterface[][] frozen = new MethodHandlerInterface[lists.length][];
            for(int i = 0; i < lists.length; i++)
            {
                frozen[i] = lists[i].toArray(MethodHandlerInterface[]::new);
            }

            return frozen;
        }

        State build(List<PluginInterface> plugins)
        {
            return new State(List.copyOf(plugins), freeze(this.checked), freeze(this.unchecked), Collections.unmodifiableMap(this.methods),
                    this.sessionFlags.toArray(SessionFlagsHandlerInterface[]::new), Map.copyOf(this.challenges), Map.copyOf(this.checks),
                    Map.copyOf(this.http), Map.copyOf(this.httpRoots));
        }
    }

    private record State(List<PluginInterface> plugins, MethodHandlerInterface[][] checked, MethodHandlerInterface[][] unchecked, Map<StandardMethod, MethodDefinition> methods,
                         SessionFlagsHandlerInterface[] sessionFlags, Map<SessionFlag, ChallengeProviderInterface> challenges,
                         Map<SessionFlag, ChallengeCheckInterface> checks, Map<String, PluginHttpHandlerInterface> http,
                         Map<String, PluginHttpHandlerInterface> httpRoots)
    {
    }
}
