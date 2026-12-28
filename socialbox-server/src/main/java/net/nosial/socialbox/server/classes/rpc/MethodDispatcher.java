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

import net.nosial.socialbox.server.classes.transport.Errors;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.classes.rpc.RpcMethods;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.Plugins;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.enums.ServerMethod;
import net.nosial.socialbox.server.objects.MethodCall;
import org.capnproto.AnyPointer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public final class MethodDispatcher
{
    private static final Logger log = LoggerFactory.getLogger(MethodDispatcher.class);

    /**
     * Runs a call. Every check happens in the specified order: the method, the session's identity, the transport,
     * authentication, a bot's features, rate limits, then the parameters.
     *
     * @param standard The method called.
     * @param context The request context.
     * @param params The call's parameters.
     * @return The result.
     * @throws SocialboxException The call's error, normalised to a standard error.
     */
    public static Object dispatch(StandardMethod standard, RequestContext context, AnyPointer.Reader params)
    {
        if(!log.isTraceEnabled())
        {
            return run(standard, context, params);
        }

        long started = System.nanoTime();
        String outcome = "failed";
        try
        {
            Object result = run(standard, context, params);
            outcome = "ok";
            return result;
        }
        catch(SocialboxException e)
        {
            outcome = e.getError().name();
            throw e;
        }
        finally
        {
            // Never the parameters or the result, which hold what users send
            log.trace("{} of session {} over {}: {} in {} us", standard.getName(), context.getSession().getUuid(), context.getTransport().getName(), outcome,
                    (System.nanoTime() - started) / 1_000);
        }
    }

    /**
     * Runs a call through the handlers that come before the checks, and turns every failure into a standard error.
     *
     * @param standard The method.
     * @param context The request context.
     * @param params The encoded parameters.
     * @return The result.
     * @throws SocialboxException If the call fails.
     */
    private static Object run(StandardMethod standard, RequestContext context, AnyPointer.Reader params)
    {
        String name = standard.getName();
        try
        {
            MethodDefinition method = ServerMethod.of(standard);
            if(method == null)
            {
                throw new SocialboxException(StandardError.RPC_METHOD_NOT_FOUND, String.format("Unknown method '%s'", name));
            }

            MethodCall call = new MethodCall(standard, context, () -> RpcMethods.readParams(standard, params));
            return MethodChain.run(Plugins.getUncheckedHandlers(standard), call, unchecked -> check(method, unchecked));
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException failure)
        {
            SocialboxException e = Errors.rpc(failure);
            if(e.is(StandardError.INTERNAL_SERVER_ERROR))
            {
                log.error("Internal failure in {}", name, failure);
                throw new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, internalMessage(failure));
            }

            if(failure instanceof IllegalArgumentException)
            {
                log.debug("{} refused its arguments", name, failure);
            }

            throw e;
        }
        catch(RuntimeException e)
        {
            log.error("Unhandled failure in {}", name, e);
            throw new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, internalMessage(e));
        }
    }

    /**
     * Runs the standard checks of a call, then the plugins' handlers and the method.
     *
     * @param method The method.
     * @param call The call, as the handlers that run before the checks left it.
     * @return The result.
     */
    private static Object check(MethodDefinition method, MethodCall call)
    {
        RequestContext context = call.getContext();
        StandardMethod standard = method.getStandardMethod();
        String name = standard.getName();
        if(!method.allowsSession(context.getSession()))
        {
            if(method.getFunctionSet() == FunctionSet.MANAGEMENT)
            {
                throw new SocialboxException(StandardError.RPC_METHOD_NOT_FOUND, String.format("Unknown method '%s'", name));
            }

            throw new SocialboxException(StandardError.METHOD_NOT_ALLOWED, String.format("This session may not call %s", name));
        }

        if(!method.allowsTransport(context.getTransport()))
        {
            throw new SocialboxException(StandardError.METHOD_NOT_SUPPORTED_ON_TRANSPORT,
                    String.format("%s is not available over %s", name, context.getTransport().getName()),
                    List.copyOf(method.getTransports()), null);
        }

        if(!method.allowsState(context.getSession()))
        {
            throw new SocialboxException(StandardError.AUTHENTICATION_REQUIRED,
                    String.format("Complete the session's challenges before calling %s", name),
                    SessionManager.toInformation(context.getSession()).challenges(), null);
        }

        BotPolicy.requireFeature(context, standard);
        method.acquireRateLimits(context);
        return MethodChain.run(Plugins.getHandlers(standard), call, checked -> method.execute(checked.getContext(), checked.getParameters()));
    }

    /**
     * Returns the message of an internal error shown to clients.
     *
     * @param e The error.
     * @return The message.
     */
    private static String internalMessage(Exception e)
    {
        return Configuration.getInstanceConfiguration().displayInternalErrors() ? e.getMessage() : "Internal server error";
    }
}
