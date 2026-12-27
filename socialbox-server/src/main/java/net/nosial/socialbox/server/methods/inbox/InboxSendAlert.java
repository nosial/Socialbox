package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Mailboxes;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.INBOX_SEND_ALERT, requireAuthentication = false)
@RateLimit(scope = RateLimitScope.NETWORK, permits = 300, seconds = 60)
public final class InboxSendAlert implements MethodInterface<InboxMethods.InboxSendAlert, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, InboxMethods.InboxSendAlert parameters)
    {
        InboxManager.requireWellFormed(parameters.delivery());
        if(parameters.delivery().category() != InboxCategory.ALERT)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "This method takes only alerts");
        }

        Mailboxes.deliverAnonymously(parameters.delivery());
        return true;
    }
}
