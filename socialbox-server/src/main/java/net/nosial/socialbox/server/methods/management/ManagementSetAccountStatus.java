package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_SET_ACCOUNT_STATUS, permission = ManagementPermission.ACCOUNTS)
public final class ManagementSetAccountStatus implements MethodInterface<ManagementMethods.ManagementSetAccountStatus, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementSetAccountStatus parameters)
    {
        return DatabaseConnection.inTransaction(() -> this.change(context, parameters));
    }

    /**
     * Sets the account's status and records it in the audit log.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return False if nothing changed.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS for a status other than active or disabled, CONFLICT if the
     * account moved.
     */
    private boolean change(RequestContext context, ManagementMethods.ManagementSetAccountStatus parameters)
    {
        AccountStatus status = switch(parameters.status())
        {
            case ACTIVE -> AccountStatus.ACTIVE;
            case DISABLED -> AccountStatus.DISABLED;
            default -> throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "An account is made active or disabled");
        };

        AccountRow account = Administrators.requireTarget(context.getSession(), parameters.account());
        if(account.status() == status)
        {
            return false;
        }

        if(account.status() == AccountStatus.MOVED)
        {
            throw new SocialboxException(StandardError.CONFLICT, "The account moved to another server");
        }

        AccountManager.updateStatus(account.uuid(), status);
        if(status == AccountStatus.ACTIVE)
        {
            // One that moved away while it was disabled is moved, not active
            AccountLogManager.settle(account, AccountLogManager.getState(account));
        }

        if(status == AccountStatus.DISABLED)
        {
            SessionManager.closeSessionsOfAccount(account.uuid());
        }

        Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_SET_ACCOUNT_STATUS.getName(), account.getAddress().toString(),
                status.getName(), parameters.reason());
        return true;
    }
}
