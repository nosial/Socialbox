package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.chats.DirectChatResult;
import net.nosial.socialbox.objects.chats.DirectDelivery;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.ServerBlocks;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.ArrayList;
import java.util.List;

@RateLimit(scope = RateLimitScope.DOMAIN, permits = 12000, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_DELIVER, hostOnly = true)
public final class ChatsDeliver implements MethodInterface<ChatsMethods.ChatsDeliver, List<DirectChatResult>>
{
    @Override
    public List<DirectChatResult> execute(RequestContext context, ChatsMethods.ChatsDeliver parameters)
    {
        String origin = context.getHostDomain();
        List<DirectChatResult> results = new ArrayList<>(parameters.deliveries().size());
        for(DirectDelivery delivery : parameters.deliveries())
        {
            try
            {
                DirectChatManager.requireWellFormed(delivery.envelope());
                if(delivery.sender() == null || !delivery.sender().domain().equals(origin) || delivery.recipient() == null ||
                        !ServerIdentity.isLocal(delivery.recipient()))
                {
                    throw new SocialboxException(StandardError.RECIPIENT_REJECTED, "Deliveries name a sender of the delivering domain and a local recipient");
                }

                if(ServerBlocks.isBlocked(delivery.sender()))
                {
                    throw new SocialboxException(StandardError.RECIPIENT_REJECTED, "This server does not take deliveries of the sender");
                }

                results.add(DirectChatManager.deliverLocally(delivery.envelope(), delivery.recipient(), delivery.sender()));
            }
            catch(SocialboxException e)
            {
                results.add(new DirectChatResult(delivery.envelope() == null ? null : delivery.envelope().eventUuid(), false, e.getError().getCode(),
                        e.getMessage()));
            }
        }

        return results;
    }
}
