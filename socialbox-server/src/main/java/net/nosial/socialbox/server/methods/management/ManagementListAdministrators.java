package net.nosial.socialbox.server.methods.management;

import java.util.List;
import net.nosial.socialbox.objects.management.ManagementAdministrator;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(StandardMethod.MANAGEMENT_LIST_ADMINISTRATORS)
public final class ManagementListAdministrators implements MethodInterface<ManagementMethods.ManagementListAdministrators, List<ManagementAdministrator>>
{
    @Override
    public List<ManagementAdministrator> execute(RequestContext context, ManagementMethods.ManagementListAdministrators parameters)
    {
        return Administrators.list();
    }
}
