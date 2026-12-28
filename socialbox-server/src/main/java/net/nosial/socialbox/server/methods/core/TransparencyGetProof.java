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
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Reach;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.TransparencyLog;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.TRANSPARENCY_GET_PROOF, requireAuthentication = false)
public final class TransparencyGetProof implements MethodInterface<CoreMethods.TransparencyGetProof, TransparencyProof>
{
    @Override
    public TransparencyProof execute(RequestContext context, CoreMethods.TransparencyGetProof parameters)
    {
        if(!ServerIdentity.isLocal(parameters.peer()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "A server answers only for its own accounts");
        }

        if(context.isHost() || context.getSession().getAccountUuid() == null || !parameters.peer().equals(context.getAddress()))
        {
            Reach.require(context, parameters.peer(), Reach.Access.KEYS, parameters.pass(), parameters.known(), null);
        }

        return TransparencyLog.prove(parameters.peer(), parameters.knownSize() == null ? 0 : parameters.knownSize());
    }
}
