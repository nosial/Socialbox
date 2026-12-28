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
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.InboxDelivery;
import net.nosial.socialbox.server.classes.Mailboxes;
import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.StrangerCaps;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.INBOX_SEND)
public final class InboxSend implements MethodInterface<InboxMethods.InboxSend, List<DeliveryResult>>
{
    @Override
    public List<DeliveryResult> execute(RequestContext context, InboxMethods.InboxSend parameters)
    {
        int max = ProtocolConstant.MAX_RECIPIENTS.getInt();
        if(parameters.deliveries().isEmpty() || parameters.deliveries().size() > max)
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "An inboxSend holds between 1 and max_recipients deliveries");
        }

        RateLimiter.acquireFanout(context, parameters.deliveries().size());
        Set<String> seen = new HashSet<>();
        for(Delivery delivery : parameters.deliveries())
        {
            InboxManager.requireWellFormed(delivery);
            if(delivery.bot() != context.getAddress().isBot())
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A delivery says whether its sender is a bot, truthfully");
            }

            if(context.getAddress().isBot())
            {
                requireBotFeature(BotPolicy.features(context.getSession().getAccountUuid()), delivery.category());
            }

            if(!seen.add(String.valueOf(delivery.deliveryUuid())))
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Every delivery has its own identifier");
            }
        }

        AccountRow sender = context.requireAccount();
        List<DeliveryResult> results = new ArrayList<>(parameters.deliveries().size());
        boolean queued = false;
        for(Delivery delivery : parameters.deliveries())
        {
            // What one account may push to one other unasked is capped. The sender's own
            // server is the only one that knows who sends, so it holds each pair to a daily allowance of invitations
            // and notifications
            String refused = StrangerCaps.check(sender.getAddress(), delivery);
            if(refused != null)
            {
                results.add(Mailboxes.failed(delivery, new SocialboxException(StandardError.RATE_LIMITED, refused,
                        Map.of(SocialboxException.RETRY_AFTER, 3600L))));
                continue;
            }

            if(ServerIdentity.isLocal(delivery.recipient()))
            {
                results.add(Mailboxes.deliverLocally(delivery, ServerIdentity.getDomain(), sender.getAddress()));
            }
            else
            {
                results.add(InboxManager.enqueue(sender, delivery));
                queued = true;
            }
        }

        if(queued)
        {
            InboxDelivery.wake();
        }

        return Mailboxes.sign(results);
    }

    /**
     * Check that a bot has the feature required to send a delivery of the given category.
     *
     * @param features The bot's features.
     * @param category The delivery's category.
     */
    private static void requireBotFeature(Set<BotFeature> features, InboxCategory category)
    {
        boolean allowed = switch(category)
        {
            case NOTIFICATION -> features.contains(BotFeature.NOTIFICATIONS);
            case INVITATION, SYSTEM -> features.contains(BotFeature.DIRECT_CHATS);
            default -> features.contains(BotFeature.INBOX);
        };

        if(!allowed)
        {
            throw new SocialboxException(StandardError.BOT_REFUSED, "The bot lacks the feature for " + category.name().toLowerCase() + " deliveries");
        }
    }
}
