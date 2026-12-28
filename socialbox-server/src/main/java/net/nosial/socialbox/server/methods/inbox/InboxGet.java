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

package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.objects.inbox.InboxBody;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 3000, seconds = 60)
@RpcMethod(value = StandardMethod.INBOX_GET)
public final class InboxGet implements MethodInterface<InboxMethods.InboxGet, List<InboxBody>>
{
    @Override
    public List<InboxBody> execute(RequestContext context, InboxMethods.InboxGet parameters)
    {
        if(parameters.itemUuids().size() > Configuration.getLimitsConfiguration().getInt(ProtocolConstant.INBOX_MAX_DELIVERIES))
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "An inboxGet asks for at most inbox_max_deliveries items");
        }

        return InboxManager.getBodies(context.requireAccount().uuid(), parameters.itemUuids());
    }
}
