package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.INBOX_LIST)
public final class InboxList implements MethodInterface<InboxMethods.InboxList, CursorPage<InboxItem>>
{
    @Override
    public CursorPage<InboxItem> execute(RequestContext context, InboxMethods.InboxList parameters)
    {
        return InboxManager.list(context.requireAccount().uuid(), parameters.after() == null ? 0 : parameters.after(),
                Configuration.getLimitsConfiguration().pageSize(parameters.limit()));
    }
}
