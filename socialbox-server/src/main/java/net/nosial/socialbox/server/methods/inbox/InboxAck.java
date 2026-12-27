package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.INBOX_ACK)
public final class InboxAck implements MethodInterface<InboxMethods.InboxAck, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, InboxMethods.InboxAck parameters)
    {
        InboxManager.ack(context.getSession().getDeviceUuid(), context.requireAccount().uuid(), parameters.position());
        return true;
    }
}
