package net.nosial.socialbox.server.methods.p2p;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.methods.P2pMethods;
import net.nosial.socialbox.objects.p2p.P2pDelivery;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Calls;
import net.nosial.socialbox.server.classes.ServerBlocks;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.DOMAIN, permits = 30000, seconds = 60)
@RpcMethod(value = StandardMethod.P2P_DELIVER_SIGNALS, hostOnly = true, requires = FunctionSet.CHATS)
public final class P2pDeliverSignals implements MethodInterface<P2pMethods.P2pDeliverSignals, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, P2pMethods.P2pDeliverSignals parameters)
    {
        int maxSize = ProtocolConstant.P2P_MAX_SIGNAL.getInt();
        for(P2pDelivery delivery : parameters.deliveries())
        {
            if(delivery == null || delivery.sender() == null || delivery.recipient() == null || !Uuids.isValid(delivery.chatUuid()) ||
                    delivery.envelope() == null || delivery.sender().isHost() || !delivery.sender().domain().equals(context.getHostDomain()) ||
                    !ServerIdentity.isLocal(delivery.recipient()) || !delivery.envelope().isWellFormed(maxSize) ||
                    !delivery.envelope().scope().equals(ChatMessage.direct(delivery.chatUuid())) || !P2pSignal.isDirectShape(delivery.envelope()))
            {
                throw new SocialboxException(StandardError.RECIPIENT_REJECTED, "Deliveries name a sender of the delivering domain, a local recipient and a direct chat's envelope");
            }
        }

        for(P2pDelivery delivery : parameters.deliveries())
        {
            AccountRow recipient = AccountManager.getAccountByUsername(delivery.recipient().username());
            if(recipient == null || !delivery.sender().equals(DirectChatManager.peerOf(recipient.uuid(), delivery.chatUuid())) ||
                    RelationshipManager.isBlocked(recipient, delivery.sender()) || ServerBlocks.isBlocked(delivery.sender()))
            {
                continue;
            }

            Calls.deliverToAccount(recipient.uuid(), delivery.envelope().stamped(delivery.sender(), 0, System.currentTimeMillis()));
        }

        return true;
    }
}
