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

import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.enums.ServerMethod;
import net.nosial.socialbox.server.classes.rpc.MethodDefinition;
import net.nosial.socialbox.enums.InputType;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.interfaces.ChallengeCheckInterface;
import net.nosial.socialbox.server.interfaces.ChallengeProviderInterface;
import net.nosial.socialbox.server.interfaces.MethodHandlerInterface;
import net.nosial.socialbox.server.interfaces.PluginHttpHandlerInterface;
import net.nosial.socialbox.server.interfaces.SessionFlagsHandlerInterface;

import java.util.Objects;

public final class PluginRegistry
{
    private final String plugin;
    private final Plugins.Builder builder;
    private boolean closed;

    /**
     * Creates the registry of a plugin.
     *
     * @param plugin The plugin's name.
     * @param builder The registrations of every plugin.
     */
    PluginRegistry(String plugin, Plugins.Builder builder)
    {
        this.plugin = plugin;
        this.builder = builder;
    }

    /**
     * Returns the name of the plugin this registry belongs to.
     *
     * @return The name.
     */
    public String getPlugin()
    {
        return this.plugin;
    }

    /**
     * Handles a method after the server's standard checks of the call (the method's session types, transports,
     * authentication and flags, a bot's features and rate limits) passed.
     *
     * @param method The method.
     * @param handler The handler.
     */
    public void onMethod(StandardMethod method, MethodHandlerInterface handler)
    {
        this.requireOpen();
        this.builder.checked[method.ordinal()].add(Objects.requireNonNull(handler));
    }

    /**
     * Handles a method before any of the server's standard checks, so the handler can answer calls the checks would
     * refuse or refuse calls they would let through. Use {@link #onMethod} unless a check itself has to change.
     *
     * @param method The method.
     * @param handler The handler.
     */
    public void onMethodUnchecked(StandardMethod method, MethodHandlerInterface handler)
    {
        this.requireOpen();
        this.builder.unchecked[method.ordinal()].add(Objects.requireNonNull(handler));
    }

    /**
     * Implements a standard method the server leaves to plugins, such as those of the reports function set. The
     * implementation declares itself with the server's own annotations ({@link
     * net.nosial.socialbox.server.annotations.RpcMethod}, {@link net.nosial.socialbox.server.annotations.RateLimit}), and the
     * server enforces them as it does for its own methods. Only one plugin may implement a method, and one the server
     * implements is changed with {@link #onMethod}.
     *
     * @param implementation The implementation.
     * @throws IllegalStateException If it does not declare a method, or takes other parameters than the method.
     */
    public void provideMethod(MethodInterface<?, ?> implementation)
    {
        this.requireOpen();
        MethodDefinition definition = new MethodDefinition(Objects.requireNonNull(implementation));
        StandardMethod method = definition.getStandardMethod();
        if(ServerMethod.isImplemented(method))
        {
            this.builder.problems.add(String.format("%s provides %s, which the server implements itself", this.plugin, method.getName()));
        }
        else if(this.builder.methods.putIfAbsent(method, definition) != null)
        {
            this.builder.problems.add(String.format("%s provides %s, which is already provided", this.plugin, method.getName()));
        }
    }

    /**
     * Changes the flags of local accounts' sessions as they are established, which adds registration and sign-in
     * steps.
     *
     * @param handler The handler.
     */
    public void onSessionFlags(SessionFlagsHandlerInterface handler)
    {
        this.requireOpen();
        this.builder.sessionFlags.add(Objects.requireNonNull(handler));
    }

    /**
     * Describes the challenge of a flag to clients, in place of the server's own description. Only one plugin may
     * describe a flag.
     *
     * @param flag The flag.
     * @param provider The provider.
     */
    public void provideChallenge(SessionFlag flag, ChallengeProviderInterface provider)
    {
        this.requireOpen();
        Objects.requireNonNull(provider);
        String owner = this.builder.challengeOwners.putIfAbsent(flag, this.plugin);
        if(owner != null)
        {
            this.builder.problems.add(String.format("%s and %s both describe the challenge %s", owner, this.plugin, flag.getName()));
            return;
        }

        this.builder.challenges.put(flag, provider);
    }

    /**
     * Checks the answers to an extension challenge the plugin offers (core section 11.1), which the server
     * routes to it from {@code verificationAnswerChallenge}. Only extension challenges answered with text take a
     * checker; a task done elsewhere ({@link SessionFlag#VER_EXTERNAL_URL}) is finished through {@link
     * net.nosial.socialbox.server.classes.managers.SessionManager#completeChallenge}. Only one plugin may check a flag.
     *
     * @param flag The flag.
     * @param checker The checker.
     * @throws IllegalArgumentException If the flag takes no checker.
     */
    public void checkChallenge(SessionFlag flag, ChallengeCheckInterface checker)
    {
        this.requireOpen();
        Objects.requireNonNull(checker);
        if(!flag.isExtension() || flag.getInputType() != InputType.TEXT)
        {
            throw new IllegalArgumentException(flag.getName() + " is not an extension challenge answered with text");
        }

        if(this.builder.checks.putIfAbsent(flag, checker) != null)
        {
            this.builder.problems.add(String.format("%s checks the challenge %s, which another plugin already checks", this.plugin, flag.getName()));
        }
    }

    /**
     * Answers HTTP requests under {@code /plugins/<plugin name>/} on the server's HTTP transport. The protocol's own
     * routes are never handed to a plugin.
     *
     * @param handler The handler.
     */
    public void onHttp(PluginHttpHandlerInterface handler)
    {
        this.requireOpen();
        Objects.requireNonNull(handler);
        if(this.builder.http.putIfAbsent(this.plugin, handler) != null)
        {
            this.builder.problems.add(String.format("%s registered two HTTP handlers", this.plugin));
        }
    }

    /**
     * Answers HTTP requests under a root path of the plugin's own, {@code /<root>/}, for an API whose addresses are
     * given to others. {@link #onHttp(PluginHttpHandlerInterface)} fits everything else. A path of the protocol and a
     * root another plugin claimed cannot be claimed.
     *
     * @param root The path's first segment, for example {@code bot}, without slashes.
     * @param handler The handler; its requests' paths start after the root.
     */
    public void onHttp(String root, PluginHttpHandlerInterface handler)
    {
        this.requireOpen();
        Objects.requireNonNull(handler);
        if(root == null || !Plugins.isClaimableRoot(root))
        {
            this.builder.problems.add(String.format("%s cannot claim the HTTP path /%s", this.plugin, root));
        }
        else if(this.builder.httpRoots.putIfAbsent(root, handler) != null)
        {
            this.builder.problems.add(String.format("%s claims the HTTP path /%s, which is already claimed", this.plugin, root));
        }
    }

    /**
     * Refuses registrations once the plugin finished loading.
     */
    private void requireOpen()
    {
        if(this.closed)
        {
            throw new IllegalStateException(this.plugin + " registered a handler after it loaded");
        }
    }

    /**
     * Ends the plugin's registrations.
     */
    void close()
    {
        this.closed = true;
    }
}
