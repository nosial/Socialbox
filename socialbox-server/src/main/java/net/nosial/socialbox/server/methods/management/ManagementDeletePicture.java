package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ProfileNotices;
import net.nosial.socialbox.server.classes.managers.PictureManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_DELETE_PICTURE, permission = ManagementPermission.ACCOUNTS)
public final class ManagementDeletePicture implements MethodInterface<ManagementMethods.ManagementDeletePicture, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementDeletePicture parameters)
    {
        return DatabaseConnection.inTransaction(() -> this.change(context, parameters));
    }

    /**
     * Deletes the account's pictures and records it in the audit log.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return False if it had none.
     */
    private boolean change(RequestContext context, ManagementMethods.ManagementDeletePicture parameters)
    {
        AccountRow account = Administrators.requireTarget(context.getSession(), parameters.account());
        boolean deleted = PictureManager.clearAccount(account.getAddress());
        if(deleted)
        {
            ProfileNotices.changed(account.uuid(), PrivacyState.PUBLIC);
            Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_DELETE_PICTURE.getName(), account.getAddress().toString(), null, parameters.reason());
        }

        return deleted;
    }
}
