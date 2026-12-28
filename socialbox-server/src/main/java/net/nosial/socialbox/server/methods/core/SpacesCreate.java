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

import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.NETWORK, permits = 25, seconds = 60)
@RpcMethod(value = StandardMethod.SPACES_CREATE, requireAuthentication = false)
public final class SpacesCreate implements MethodInterface<CoreMethods.SpacesCreate, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SpacesCreate parameters)
    {
        if(!Configuration.getLimitsConfiguration().getFlag(ServerProperty.PRIVATE_SPACES))
        {
            throw new SocialboxException(StandardError.FEATURE_DISABLED, "This server hosts no private spaces");
        }

        PrivateSpaceManager.create(context.getSession(), Spaces.requirePrivate(parameters.space()), parameters.nonce(), parameters.accessKey(),
                parameters.adminKey(), parameters.ownerKey(), parameters.proof());
        return true;
    }
}
