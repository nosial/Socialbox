package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.management.ManagementServerInfo;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(StandardMethod.MANAGEMENT_GET_SERVER)
public final class ManagementGetServer implements MethodInterface<ManagementMethods.ManagementGetServer, ManagementServerInfo>
{
    @Override
    public ManagementServerInfo execute(RequestContext context, ManagementMethods.ManagementGetServer parameters)
    {
        return Administrators.serverInfo();
    }
}
