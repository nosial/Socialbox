package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Alerts;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.INBOX_DISMISS_ALERTS)
public final class InboxDismissAlerts implements MethodInterface<InboxMethods.InboxDismissAlerts, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, InboxMethods.InboxDismissAlerts parameters)
    {
        Alerts.dismiss(context.requireAccount().uuid(), parameters.itemUuids());
        return true;
    }
}
