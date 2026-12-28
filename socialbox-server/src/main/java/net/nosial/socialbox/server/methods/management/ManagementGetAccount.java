package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.management.ManagementAccountInfo;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 120, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_GET_ACCOUNT, permission = ManagementPermission.ACCOUNTS)
public final class ManagementGetAccount implements MethodInterface<ManagementMethods.ManagementGetAccount, ManagementAccountInfo>
{
    @Override
    public ManagementAccountInfo execute(RequestContext context, ManagementMethods.ManagementGetAccount parameters)
    {
        return Administrators.accountInfo(Administrators.requireAccount(parameters.account()), true);
    }
}
