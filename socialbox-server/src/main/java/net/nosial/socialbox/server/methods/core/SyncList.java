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
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.SyncManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SYNC_LIST)
public final class SyncList implements MethodInterface<CoreMethods.SyncList, CursorPage<SyncRecord>>
{
    @Override
    public CursorPage<SyncRecord> execute(RequestContext context, CoreMethods.SyncList parameters)
    {
        long after = parameters.after() == null ? 0 : parameters.after();
        SyncManager.ack(context.getSession().getDeviceUuid(), context.requireAccount().uuid(), after);
        return SyncManager.list(context.requireAccount().uuid(), after, Configuration.getLimitsConfiguration().pageSize(parameters.limit()));
    }
}
