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

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.ServerBlocks;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.DOMAIN, permits = 3000, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_ADMIT_DIRECT, hostOnly = true)
public final class ChatsAdmitDirect implements MethodInterface<ChatsMethods.ChatsAdmitDirect, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ChatsMethods.ChatsAdmitDirect parameters)
    {
        if(parameters.sender() == null || !parameters.sender().domain().equals(context.getHostDomain()) || parameters.recipient() == null ||
                !ServerIdentity.isLocal(parameters.recipient()))
        {
            throw new SocialboxException(StandardError.RECIPIENT_REJECTED, "A bot's chat names a bot of the calling domain and a local account");
        }

        if(ServerBlocks.isBlocked(parameters.sender()))
        {
            throw new SocialboxException(StandardError.RECIPIENT_REJECTED, "This server does not take deliveries of the sender");
        }

        DirectChatManager.admit(parameters.recipient(), parameters.sender(), parameters.chatUuid(), parameters.aliasKey(), parameters.grant());
        return true;
    }
}
