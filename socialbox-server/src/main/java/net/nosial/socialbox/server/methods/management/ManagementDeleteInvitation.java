package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.server.classes.managers.InvitationManager;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_DELETE_INVITATION, permission = ManagementPermission.INVITATIONS)
public final class ManagementDeleteInvitation implements MethodInterface<ManagementMethods.ManagementDeleteInvitation, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementDeleteInvitation parameters)
    {
        return DatabaseConnection.inTransaction(() -> this.change(context, parameters));
    }

    /**
     * Deletes the invitation and records it in the audit log.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return False if there is no such invitation.
     */
    private boolean change(RequestContext context, ManagementMethods.ManagementDeleteInvitation parameters)
    {
        PeerAddress creator = InvitationManager.deleteAny(parameters.invitationUuid());
        if(creator == null)
        {
            return false;
        }

        Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_DELETE_INVITATION.getName(), creator.toString(), parameters.invitationUuid().toString());
        return true;
    }
}
