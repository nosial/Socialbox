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

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.PeerResolver;
import net.nosial.socialbox.server.classes.Reach;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.ACCOUNTS_GET_SELF, external = true, operator = true, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED, SessionFlag.AUTHENTICATION_REQUIRED})
public final class AccountsGetSelf implements MethodInterface<CoreMethods.AccountsGetSelf, Peer>
{
    @Override
    public Peer execute(RequestContext context, CoreMethods.AccountsGetSelf parameters)
    {
        if(Administrators.isOperator(context.getSession()))
        {
            return PeerResolver.resolvePeer(context, context.getAddress(), null);
        }

        if(context.getSession().getAccountUuid() == null)
        {
            return new Peer(context.getAddress(), null, List.of(), List.of(), context.getSession().getCreated(), null, null);
        }

        // An unauthenticated claim of an existing account proves nothing yet, so show it what anyone may see
        return PeerResolver.toPeer(context.requireAccount(), context.getSession().hasFlag(SessionFlag.AUTHENTICATION_REQUIRED) ? Reach.Access.PUBLIC : Reach.Access.OWNER);
    }
}
