package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.INBOX_GET_SETTINGS)
public final class InboxGetSettings implements MethodInterface<InboxMethods.InboxGetSettings, InboxSettings>
{
    @Override
    public InboxSettings execute(RequestContext context, InboxMethods.InboxGetSettings parameters)
    {
        return InboxManager.getSettings(context.requireAccount().uuid());
    }
}
