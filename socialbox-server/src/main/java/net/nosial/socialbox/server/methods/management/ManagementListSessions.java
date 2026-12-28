package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 120, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_LIST_SESSIONS, permission = ManagementPermission.ACCOUNTS)
public final class ManagementListSessions implements MethodInterface<ManagementMethods.ManagementListSessions, List<AccountSession>>
{
    @Override
    public List<AccountSession> execute(RequestContext context, ManagementMethods.ManagementListSessions parameters)
    {
        return AccountLogManager.getState(Administrators.requireAccount(parameters.account())).getSessions();
    }
}
