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

package net.nosial.socialbox.server.classes.rpc;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.classes.rpc.RpcMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.configuration.CapabilitiesConfiguration;
import net.nosial.socialbox.server.enums.RateClass;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.SessionRow;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

public final class MethodDefinition
{
    private final MethodInterface<?, ?> implementation;
    private final Class<Record> parameterType;
    private final RpcMethod declaration;
    private final Set<TransportType> transports;
    private final RateLimit[] rateLimits;
    private final RateClass rateClass;

    /**
     * Reads the declaration of an implementation.
     *
     * @param implementation The implementation.
     * @throws IllegalStateException If it is not annotated, or takes other parameters than the method.
     */
    @SuppressWarnings("unchecked")
    public MethodDefinition(MethodInterface<?, ?> implementation)
    {
        Class<?> implementationClass = implementation.getClass();
        this.implementation = implementation;
        this.declaration = implementationClass.getAnnotation(RpcMethod.class);
        if(this.declaration == null)
        {
            throw new IllegalStateException(implementationClass.getName() + " is not annotated with @RpcMethod");
        }

        this.parameterType = (Class<Record>) resolveParameterType(implementationClass);
        Class<? extends Record> contract = RpcMethods.parameterClass(this.declaration.value());
        if(this.parameterType != contract)
        {
            throw new IllegalStateException(implementationClass.getName() + " takes " + this.parameterType.getName() +
                    ", but the parameter record of " + this.declaration.value() + " is " + contract.getName());
        }

        this.transports = toSet(TransportType.class, this.declaration.transports());
        this.rateLimits = implementationClass.getAnnotationsByType(RateLimit.class);
        this.rateClass = RateClass.of(this.getName(), false);
    }

    /**
     * Takes one call from each of the method's rate limits.
     *
     * @param context The request context.
     * @throws SocialboxException With RATE_LIMITED if a limit is exhausted.
     */
    public void acquireRateLimits(RequestContext context)
    {
        if(this.declaration.value() != StandardMethod.SESSIONS_REFILL)
        {
            RateLimiter.acquireClass(this.getName(), this.rateClass, context);
        }

        if(this.rateLimits.length > 0)
        {
            RateLimiter.acquire(this.getName(), this.rateLimits, context);
        }
    }

    /**
     * Returns whether the function set the method belongs to is enabled on this server. Methods of function sets this server does not run
     * are unknown to the dispatcher.
     *
     * @return True if enabled.
     */
    public boolean isEnabled()
    {
        CapabilitiesConfiguration capabilities = Configuration.getCapabilitiesConfiguration();
        if(!capabilities.isEnabled(this.getFunctionSet()))
        {
            return false;
        }

        FunctionSet[] requires = this.declaration.requires();
        return requires.length == 0 || Arrays.stream(requires).anyMatch(capabilities::isEnabled);
    }

    /**
     * Returns the function set the method belongs to.
     *
     * @return The function set.
     */
    public FunctionSet getFunctionSet()
    {
        return this.declaration.value().getFunctionSet();
    }

    /**
     * Returns the standard method implemented.
     *
     * @return The standard method.
     */
    public StandardMethod getStandardMethod()
    {
        return this.declaration.value();
    }

    /**
     * Returns the simple name of the implementing class.
     *
     * @return The class name.
     */
    public String getImplementationName()
    {
        return this.implementation.getClass().getSimpleName();
    }

    /**
     * Returns the RPC method name.
     *
     * @return The method name.
     */
    public String getName()
    {
        return this.declaration.value().getName();
    }

    /**
     * Returns the transports the method is available on.
     *
     * @return The transports.
     */
    public Set<TransportType> getTransports()
    {
        return this.transports;
    }

    /**
     * Returns whether the session's identity may call the method. Every session may call methods without
     * authentication, otherwise local accounts may, and sessions of other domains when the method is external.
     * Management methods are open only to this server's administrators who hold the method's permission, and its operator has no account of its own.
     *
     * @param session The session.
     * @return True if allowed.
     */
    public boolean allowsSession(SessionRow session)
    {
        if(this.getFunctionSet() == FunctionSet.MANAGEMENT)
        {
            // Only this server's own administrators, never another domain's session, whatever the declaration says
            ManagementPermission permission = this.declaration.permission();
            return permission == ManagementPermission.UNKNOWN ? Administrators.isAdministrator(session) : Administrators.has(session, permission);
        }

        if(session.isHost() && ServerIdentity.isLocal(session.getAddress()))
        {
            return Administrators.isOperator(session) && (!this.declaration.requireAuthentication() || (this.declaration.operator() &&
                    (this.getFunctionSet() != FunctionSet.BOTS || Configuration.getManagementConfiguration().hostBots())));
        }

        if(this.declaration.hostOnly())
        {
            return session.isHost();
        }

        if(!this.declaration.requireAuthentication())
        {
            return true;
        }

        return session.getAccountUuid() != null || (this.declaration.external() && session.isExternal());
    }

    /**
     * Returns whether the method is available on a transport.
     *
     * @param transport The transport.
     * @return True if available.
     */
    public boolean allowsTransport(TransportType transport)
    {
        return this.transports.contains(transport);
    }

    /**
     * Returns whether the session's authentication state allows the method.
     *
     * @param session The session.
     * @return True if allowed.
     */
    public boolean allowsState(SessionRow session)
    {
        if(session.hasFlag(SessionFlag.VER_INVITATION))
        {
            return !this.declaration.requireAuthentication() || this.getStandardMethod() == StandardMethod.VERIFICATION_ANSWER_INVITATION;
        }

        if(session.hasFlag(SessionFlag.LOG_IMPORT))
        {
            return !this.declaration.requireAuthentication() || this.getStandardMethod() == StandardMethod.ACCOUNTS_IMPORT_LOG;
        }

        return !this.declaration.requireAuthentication() || session.isAuthenticated() || session.hasAnyFlag(this.declaration.allowedFlags());
    }

    /**
     * Executes the method.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return The result.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Object execute(RequestContext context, Record parameters)
    {
        return ((MethodInterface) this.implementation).execute(context, (Record & MethodParametersInterface) parameters);
    }

    /**
     * Finds the parameter record type of an implementation.
     *
     * @param implementationClass The implementation class.
     * @return The parameter record type.
     */
    private static Class<?> resolveParameterType(Class<?> implementationClass)
    {
        for(Type type : implementationClass.getGenericInterfaces())
        {
            if(type instanceof ParameterizedType parameterized && parameterized.getRawType() == MethodInterface.class &&
                    parameterized.getActualTypeArguments()[0] instanceof Class<?> parameterClass)
            {
                return parameterClass;
            }
        }

        throw new IllegalStateException(implementationClass.getName() + " must implement MethodInterface with a parameter record");
    }

    /**
     * Copies an array into an enum set.
     *
     * @param type The enum type.
     * @param values The values.
     * @param <E> The enum type.
     * @return The set.
     */
    private static <E extends Enum<E>> Set<E> toSet(Class<E> type, E[] values)
    {
        Set<E> set = EnumSet.noneOf(type);
        set.addAll(Arrays.asList(values));
        return Set.copyOf(set);
    }
}
