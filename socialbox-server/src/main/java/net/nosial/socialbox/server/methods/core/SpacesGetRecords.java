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
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SPACES_GET_RECORDS, requireAuthentication = false)
public final class SpacesGetRecords implements MethodInterface<CoreMethods.SpacesGetRecords, CursorPage<SealedRecord>>
{
    @Override
    public CursorPage<SealedRecord> execute(RequestContext context, CoreMethods.SpacesGetRecords parameters)
    {
        SpaceAddressInterface space = Spaces.requirePrivate(parameters.space());
        long after = parameters.after() == null ? 0 : parameters.after();
        int limit = parameters.limit() == null ? 0 : parameters.limit();
        PrivateSpaceManager.requireAccess(context.getSession(), space, StandardMethod.SPACES_GET_RECORDS.getName(), SpaceCryptography.digestGet(after, limit),
                parameters.proof(), false);
        int max = ProtocolConstant.MAX_PAGE.getInt();
        return PrivateSpaceManager.get(space, after, limit <= 0 ? max : Math.min(limit, max));
    }
}
