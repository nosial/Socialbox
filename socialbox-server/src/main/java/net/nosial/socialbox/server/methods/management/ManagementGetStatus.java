package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.server.classes.ServerStatus;
import net.nosial.socialbox.objects.management.ManagementStatus;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_GET_STATUS, permission = ManagementPermission.SERVER)
public final class ManagementGetStatus implements MethodInterface<ManagementMethods.ManagementGetStatus, ManagementStatus>
{
    @Override
    public ManagementStatus execute(RequestContext context, ManagementMethods.ManagementGetStatus parameters)
    {
        return ServerStatus.get();
    }
}
