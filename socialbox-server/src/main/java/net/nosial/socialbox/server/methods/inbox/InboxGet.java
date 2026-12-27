package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.objects.inbox.InboxBody;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 3000, seconds = 60)
@RpcMethod(value = StandardMethod.INBOX_GET)
public final class InboxGet implements MethodInterface<InboxMethods.InboxGet, List<InboxBody>>
{
    @Override
    public List<InboxBody> execute(RequestContext context, InboxMethods.InboxGet parameters)
    {
        if(parameters.itemUuids().size() > Configuration.getLimitsConfiguration().getInt(ProtocolConstant.INBOX_MAX_DELIVERIES))
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "An inboxGet asks for at most inbox_max_deliveries items");
        }

        return InboxManager.getBodies(context.requireAccount().uuid(), parameters.itemUuids());
    }
}
