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
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.contacts.RelationshipEntryType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.GRANTS_REVOKE)
public final class GrantsRevoke implements MethodInterface<CoreMethods.GrantsRevoke, RelationshipHead>
{
    @Override
    public RelationshipHead execute(RequestContext context, CoreMethods.GrantsRevoke parameters)
    {
        if(parameters.entry().type() != RelationshipEntryType.REVOKE)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The revocation list takes revocations");
        }

        return RelationshipManager.append(context.requireAccount(), context.getSession().getIdentityKey(), parameters.entry());
    }
}
