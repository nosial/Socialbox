package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SERVER_GET_INFO, requireAuthentication = false)
public final class ServerGetInfo implements MethodInterface<CoreMethods.ServerGetInfo, ServerInfo>
{
    @Override
    public ServerInfo execute(RequestContext context, CoreMethods.ServerGetInfo parameters)
    {
        return ServerIdentity.getServerInfo();
    }
}
