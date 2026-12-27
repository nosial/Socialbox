package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.ContactRequests;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.INBOX_REQUEST, external = true)
public final class InboxRequest implements MethodInterface<InboxMethods.InboxRequest, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, InboxMethods.InboxRequest parameters)
    {
        ContactRequests.request(context.getAddress(), parameters.recipient(), parameters.pass(), parameters.note());
        return true;
    }
}
