package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.UPDATES_UNSUBSCRIBE, requireAuthentication = false)
public final class UpdatesUnsubscribe implements MethodInterface<CoreMethods.UpdatesUnsubscribe, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.UpdatesUnsubscribe parameters)
    {
        return UpdateHub.unsubscribe(context.getSession(), parameters.streams());
    }
}
