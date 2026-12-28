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
import net.nosial.socialbox.objects.updates.UpdateBatch;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.classes.rpc.SessionRpc;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.UPDATES_SUBSCRIBE, requireAuthentication = false)
public final class UpdatesSubscribe implements MethodInterface<CoreMethods.UpdatesSubscribe, UpdateBatch>
{
    @Override
    public UpdateBatch execute(RequestContext context, CoreMethods.UpdatesSubscribe parameters)
    {
        SessionRpc rpc = SessionRpc.of(context.getSession());
        rpc.listen(context, parameters.listener());
        if(parameters.streams() != null && parameters.streams().isEmpty())
        {
            // Subscribing would end an opt-out, so the defaults are left to UpdateHub.autoSubscribe, which keeps it
            return new UpdateBatch(List.of());
        }

        List<UpdateCursor> streams = parameters.streams() == null ? UpdateHub.selected(context.getSession()) : parameters.streams();
        return UpdateHub.subscribe(context.getSession(), rpc, streams, UpdateHub.types(context.getSession(), parameters.types()),
                StandardMethod.UPDATES_SUBSCRIBE.getName());
    }
}
