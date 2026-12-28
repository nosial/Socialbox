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
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSignal;
import net.nosial.socialbox.objects.chats.DirectSignal;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.ChatAccess;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.SignalForwarder;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

import java.time.Duration;
import java.util.UUID;

@RateLimit(scope = RateLimitScope.SESSION, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_SIGNAL, requireAuthentication = false)
public final class ChatsSignal implements MethodInterface<ChatsMethods.ChatsSignal, Boolean>
{
    private static final Cache<String, Boolean> FORWARDED = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(Duration.ofSeconds(1)).build();

    @Override
    public Boolean execute(RequestContext context, ChatsMethods.ChatsSignal parameters)
    {
        String type = parameters.type() == null ? ChatSignal.TYPING : parameters.type();
        if(ChatSignal.CALL.equals(type) || ChatSignal.ENDED.equals(type))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Only the origin sends this signal");
        }

        BotPolicy.requireFeature(context, parameters.chatUuid() != null ? BotFeature.DIRECT_CHATS : BotFeature.GROUPS);
        if(parameters.chatUuid() != null)
        {
            AccountRow self = context.requireAccount();
            PeerAddress peer = DirectChatManager.peerOf(self.uuid(), parameters.chatUuid());
            if(peer == null)
            {
                throw new SocialboxException(StandardError.NOT_FOUND, DirectChatManager.ERROR_NOT_FOUND);
            }

            ChatSignal signal = new ChatSignal(ChatMessage.direct(parameters.chatUuid()), null, type, parameters.sealed());
            UpdateHub.signal(UpdateHub.topic(UpdateStreams.DIRECT, self.uuid()), signal, context.getSession());
            if(!ServerIdentity.isLocal(peer))
            {
                forward(self.getAddress(), peer, parameters.chatUuid(), type, parameters.sealed());
                return true;
            }

            AccountRow local = AccountManager.getAccountByUsername(peer.username());
            if(local != null && self.getAddress().equals(DirectChatManager.peerOf(local.uuid(), parameters.chatUuid())) &&
                    !RelationshipManager.isBlocked(local, self.getAddress()))
            {
                UpdateHub.signal(UpdateHub.topic(UpdateStreams.DIRECT, local.uuid()), signal, null);
            }

            return true;
        }

        ChatAddress chat = ChatAccess.require(context.getSession(), parameters.chat(), parameters.proof(),
                StandardMethod.CHATS_SIGNAL.getName());
        if(chat.isPrivate())
        {
            UpdateHub.signal(chat.toString(), new ChatSignal(chat.toString(), null, type, parameters.sealed()), context.getSession());
            return true;
        }

        PeerAddress from = context.getAddress();
        if(from == null || context.isHost() || !ChatRules.isMember(ChatManager.require(chat), from, ChatManager.isJoined(chat, from)))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Only members signal in a chat");
        }

        UpdateHub.signal(chat.toString(), new ChatSignal(chat.toString(), from, type, null), context.getSession());
        return true;
    }

    /**
     * Forwards a signal to the peer of a direct chat, if it is not local and the signal has not been forwarded in the last second.
     *
     * @param sender The sender of the signal.
     * @param peer The peer of the direct chat.
     * @param chatUuid The UUID of the direct chat.
     * @param type The type of the signal.
     * @param sealed The sealed content of the signal, if any.
     */
    private static void forward(PeerAddress sender, PeerAddress peer, UUID chatUuid, String type, byte[] sealed)
    {
        if(sealed == null || FORWARDED.asMap().putIfAbsent(sender + "/" + chatUuid, Boolean.TRUE) != null)
        {
            return;
        }

        SignalForwarder.forward(new DirectSignal(sender, peer, chatUuid, type, sealed));
    }
}
