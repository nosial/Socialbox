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

package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.management.ManagementSpaceInfo;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 120, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_LIST_SPACES, permission = ManagementPermission.CONTENT, requires = {FunctionSet.BOARDS, FunctionSet.CHATS})
public final class ManagementListSpaces implements MethodInterface<ManagementMethods.ManagementListSpaces, Page<ManagementSpaceInfo>>
{
    @Override
    public Page<ManagementSpaceInfo> execute(RequestContext context, ManagementMethods.ManagementListSpaces parameters)
    {
        FunctionSet set = NamedEnumInterface.fromName(FunctionSet.class, parameters.type());
        if(set != FunctionSet.BOARDS && set != FunctionSet.CHATS)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Spaces are listed by type, boards or chats");
        }

        if(!Configuration.getCapabilitiesConfiguration().isEnabled(set))
        {
            throw new SocialboxException(StandardError.FEATURE_DISABLED, "This server does not run " + set.getName());
        }

        int page = parameters.page().number();
        int size = Configuration.getLimitsConfiguration().pageSize(parameters.page().limit());
        if(Boolean.TRUE.equals(parameters.privateSpaces()))
        {
            return PrivateSpaceManager.hosted(set == FunctionSet.BOARDS ? "board" : "chat", page, size);
        }

        return set == FunctionSet.BOARDS ? BoardManager.hosted(parameters.query(), page, size) : ChatManager.hosted(parameters.query(), page, size);
    }
}
