package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.InvitationManager;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.management.ManagementInvitationEntry;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_LIST_INVITATIONS, permission = ManagementPermission.INVITATIONS)
public final class ManagementListInvitations implements MethodInterface<ManagementMethods.ManagementListInvitations, Page<ManagementInvitationEntry>>
{
    @Override
    public Page<ManagementInvitationEntry> execute(RequestContext context, ManagementMethods.ManagementListInvitations parameters)
    {
        return InvitationManager.listAll(parameters.page().number(), Configuration.getLimitsConfiguration().pageSize(parameters.page().limit()));
    }
}
