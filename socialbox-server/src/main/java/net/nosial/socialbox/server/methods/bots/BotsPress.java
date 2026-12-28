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

package net.nosial.socialbox.server.methods.bots;

import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.ButtonPress;
import net.nosial.socialbox.objects.methods.BotsMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.EventJournal;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.BotManager;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 120, seconds = 60)
@RateLimit(scope = RateLimitScope.DOMAIN, permits = 30000, seconds = 60)
@RpcMethod(value = StandardMethod.BOTS_PRESS, external = true)
public final class BotsPress implements MethodInterface<BotsMethods.BotsPress, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, BotsMethods.BotsPress parameters)
    {
        PeerAddress presser = context.getAddress();
        if(presser == null || presser.isHost())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Accounts press buttons, hosts do not");
        }

        ButtonPress press = new ButtonPress(presser, parameters.action(), parameters.messageUuid(), parameters.chatUuid(), parameters.space(),
                parameters.contentSha256());
        if(!press.isWellFormed())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A press names an action, a message, at most one direct chat or public space, and that content's hash");
        }

        PeerAddress address = parameters.bot();
        if(address.isHost() && ServerIdentity.isLocal(address))
        {
            // The core takes a host's presses and does nothing more, and plugins act on them by wrapping this method
            return true;
        }

        AccountRow bot = address.isBot() && ServerIdentity.isLocal(address) ? AccountManager.getAccountByUsername(address.username()) : null;
        if(bot == null || BotManager.profile(bot.uuid()) == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "No such bot here");
        }

        if(presser.equals(address) || RelationshipManager.isBlocked(bot, presser) || !BotManager.features(bot.uuid()).contains(press.feature()) ||
                (press.chatUuid() != null && !presser.equals(DirectChatManager.peerOf(bot.uuid(), press.chatUuid()))))
        {
            return true;
        }

        EventJournal.publish(bot.uuid(), EventType.BOTS_PRESS, press);
        return true;
    }
}
