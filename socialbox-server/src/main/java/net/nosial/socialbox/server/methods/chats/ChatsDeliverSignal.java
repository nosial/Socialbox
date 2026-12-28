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
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSignal;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.ServerBlocks;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

import net.nosial.socialbox.objects.chats.DirectSignal;

@RateLimit(scope = RateLimitScope.DOMAIN, permits = 30000, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_DELIVER_SIGNAL, hostOnly = true)
public final class ChatsDeliverSignal implements MethodInterface<ChatsMethods.ChatsDeliverSignal, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ChatsMethods.ChatsDeliverSignal parameters)
    {
        for(DirectSignal signal : parameters.signals())
        {
            if(signal == null || !signal.isWellFormed() || !signal.sender().domain().equals(context.getHostDomain()) ||
                    !ServerIdentity.isLocal(signal.recipient()))
            {
                throw new SocialboxException(StandardError.RECIPIENT_REJECTED, "Signals name a sender of the delivering domain and a local recipient");
            }
        }

        for(DirectSignal signal : parameters.signals())
        {
            AccountRow recipient = AccountManager.getAccountByUsername(signal.recipient().username());
            if(recipient == null || !signal.sender().equals(DirectChatManager.peerOf(recipient.uuid(), signal.chatUuid())) ||
                    RelationshipManager.isBlocked(recipient, signal.sender()) || ServerBlocks.isBlocked(signal.sender()))
            {
                continue;
            }

            UpdateHub.signal(UpdateHub.topic(UpdateStreams.DIRECT, recipient.uuid()), new ChatSignal(ChatMessage.direct(signal.chatUuid()), null,
                    signal.type() == null ? ChatSignal.TYPING : signal.type(), signal.sealed()), null);
        }

        return true;
    }
}
