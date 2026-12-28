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
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.NETWORK, permits = 25, seconds = 60)
@RpcMethod(value = StandardMethod.SPACES_SET_OWNER_KEY, requireAuthentication = false)
public final class SpacesSetOwnerKey implements MethodInterface<CoreMethods.SpacesSetOwnerKey, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SpacesSetOwnerKey parameters)
    {
        SpaceAddressInterface space = Spaces.requirePrivate(parameters.space());
        TypedKey previous = PrivateSpaceManager.requireOwner(context.getSession(), space, StandardMethod.SPACES_SET_OWNER_KEY.getName(),
                SpaceCryptography.digestSetOwnerKey(parameters.ownerKey()), parameters.proof());
        PrivateSpaceManager.setOwnerKey(space, previous, parameters.ownerKey());
        return true;
    }
}
