package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.PING, requireAuthentication = false)
public final class Ping implements MethodInterface<CoreMethods.Ping, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.Ping parameters)
    {
        return true;
    }
}
