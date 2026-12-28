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

package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.server.classes.rpc.MethodDefinition;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.ServerMethod;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RpcMethod(value = StandardMethod.SESSIONS_LIST_METHODS, requireAuthentication = false)
public final class SessionsListMethods implements MethodInterface<CoreMethods.SessionsListMethods, Map<String, List<String>>>
{
    @Override
    public Map<String, List<String>> execute(RequestContext context, CoreMethods.SessionsListMethods parameters)
    {
        Map<String, List<String>> methods = new LinkedHashMap<>();
        for(MethodDefinition method : ServerMethod.definitions())
        {
            if(method.isEnabled() && method.allowsSession(context.getSession()) && method.allowsTransport(context.getTransport()) &&
                    method.allowsState(context.getSession()) && allowedForBot(context, method))
            {
                methods.computeIfAbsent(method.getFunctionSet().getName(), set -> new ArrayList<>()).add(method.getName());
            }
        }

        return methods;
    }

    /**
     * Returns whether a bot's features allow a method; true for accounts that are not bots.
     *
     * @param context The request context.
     * @param method The method.
     * @return True if it may be called.
     */
    private static boolean allowedForBot(RequestContext context, MethodDefinition method)
    {
        try
        {
            BotPolicy.requireFeature(context, method.getStandardMethod());
            return true;
        }
        catch(SocialboxException e)
        {
            return false;
        }
    }
}
