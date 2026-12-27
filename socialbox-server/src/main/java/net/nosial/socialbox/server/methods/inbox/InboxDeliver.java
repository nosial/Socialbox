package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.Mailboxes;
import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.ArrayList;
import java.util.List;

@RpcMethod(value = StandardMethod.INBOX_DELIVER, hostOnly = true)
public final class InboxDeliver implements MethodInterface<InboxMethods.InboxDeliver, List<DeliveryResult>>
{
    @Override
    public List<DeliveryResult> execute(RequestContext context, InboxMethods.InboxDeliver parameters)
    {
        int max = Configuration.getLimitsConfiguration().getInt(ProtocolConstant.INBOX_MAX_DELIVERIES);
        if(parameters.deliveries().isEmpty() || parameters.deliveries().size() > max)
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "An inboxDeliver holds between 1 and inbox_max_deliveries deliveries");
        }

        String origin = context.getHostDomain();
        int perMinute = Configuration.getInboxConfiguration().inboundPerDomainPerMinute();
        List<DeliveryResult> results = new ArrayList<>(parameters.deliveries().size());
        for(Delivery delivery : parameters.deliveries())
        {
            try
            {
                RateLimiter.acquire("inbox-inbound/" + origin, perMinute, 60);
                InboxManager.requireWellFormed(delivery);
                results.add(Mailboxes.deliverLocally(delivery, origin, null));
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                results.add(Mailboxes.failed(delivery, e));
            }
        }

        return Mailboxes.sign(results);
    }
}
