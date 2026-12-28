package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.AccountErasure;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_DELETE_ACCOUNT, permission = ManagementPermission.ACCOUNTS)
public final class ManagementDeleteAccount implements MethodInterface<ManagementMethods.ManagementDeleteAccount, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementDeleteAccount parameters)
    {
        AccountRow account = Administrators.requireTarget(context.getSession(), parameters.account());
        AccountErasure.erase(account, () -> Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_DELETE_ACCOUNT.getName(), account.getAddress().toString(), null, parameters.reason()));
        return true;
    }
}
