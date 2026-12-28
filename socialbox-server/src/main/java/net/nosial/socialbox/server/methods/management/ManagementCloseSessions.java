package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_CLOSE_SESSIONS, permission = ManagementPermission.ACCOUNTS)
public final class ManagementCloseSessions implements MethodInterface<ManagementMethods.ManagementCloseSessions, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementCloseSessions parameters)
    {
        return DatabaseConnection.inTransaction(() -> this.change(context, parameters));
    }

    /**
     * Closes the account's sessions and records it in the audit log.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return True once closed.
     */
    private boolean change(RequestContext context, ManagementMethods.ManagementCloseSessions parameters)
    {
        AccountRow account = Administrators.requireTarget(context.getSession(), parameters.account());
        SessionManager.closeSessionsOfAccount(account.uuid());
        Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_CLOSE_SESSIONS.getName(), account.getAddress().toString(), null, parameters.reason());
        return true;
    }
}
