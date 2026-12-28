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

package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.chats.ChatInfo;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.NETWORK, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_LIST_DIRECTORY, requireAuthentication = false)
public final class ChatsListDirectory implements MethodInterface<ChatsMethods.ChatsListDirectory, Page<ChatInfo>>
{
    @Override
    public Page<ChatInfo> execute(RequestContext context, ChatsMethods.ChatsListDirectory parameters)
    {
        return ChatManager.directory(parameters.query(), parameters.page().number(), Configuration.getLimitsConfiguration().pageSize(parameters.page().limit()));
    }
}
