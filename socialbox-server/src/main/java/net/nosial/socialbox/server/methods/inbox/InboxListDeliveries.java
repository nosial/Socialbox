package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.INBOX_LIST_DELIVERIES)
public final class InboxListDeliveries implements MethodInterface<InboxMethods.InboxListDeliveries, List<DeliveryResult>>
{
    @Override
    public List<DeliveryResult> execute(RequestContext context, InboxMethods.InboxListDeliveries parameters)
    {
        return InboxManager.getDeliveries(context.requireAccount().uuid(), parameters.deliveryUuids());
    }
}
