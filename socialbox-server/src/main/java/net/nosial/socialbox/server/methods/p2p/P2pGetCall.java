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

package net.nosial.socialbox.server.methods.p2p;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.methods.P2pMethods;
import net.nosial.socialbox.objects.p2p.P2pCall;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Calls;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.SESSION, permits = 600, seconds = 60)
@RpcMethod(value = StandardMethod.P2P_GET_CALL, requireAuthentication = false, external = true, requires = {FunctionSet.CHATS, FunctionSet.BOARDS})
public final class P2pGetCall implements MethodInterface<P2pMethods.P2pGetCall, P2pCall>
{
    @Override
    public P2pCall execute(RequestContext context, P2pMethods.P2pGetCall parameters)
    {
        SpaceAddressInterface space = P2pScopes.require(context, parameters.scope(), parameters.proof(), StandardMethod.P2P_GET_CALL.getName());
        return Calls.get(space.toString());
    }
}
