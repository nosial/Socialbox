package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_PROMOTE, permission = ManagementPermission.PROMOTE)
public final class ManagementPromote implements MethodInterface<ManagementMethods.ManagementPromote, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementPromote parameters)
    {
        return Administrators.promote(context.getSession(), parameters.account(), parameters.permissions(), parameters.reason());
    }
}
