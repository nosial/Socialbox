package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.inbox.InboxChange;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 1500, seconds = 60)
@RpcMethod(value = StandardMethod.INBOX_DELETE)
public final class InboxDelete implements MethodInterface<InboxMethods.InboxDelete, List<InboxChange>>
{
    @Override
    public List<InboxChange> execute(RequestContext context, InboxMethods.InboxDelete parameters)
    {
        AccountRow peer = context.requireAccount();
        List<InboxChange> changes = InboxManager.delete(peer.uuid(), parameters.itemUuids());
        if(!changes.isEmpty())
        {
            UpdateHub.changed(peer.uuid(), UpdateStreams.INBOX);
        }

        return changes;
    }
}
