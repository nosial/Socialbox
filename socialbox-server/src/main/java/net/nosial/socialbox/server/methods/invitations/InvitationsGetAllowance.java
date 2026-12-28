package net.nosial.socialbox.server.methods.invitations;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.accounts.InvitationAllowance;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.managers.InvitationManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.INVITATIONS_GET_ALLOWANCE, operator = true)
public final class InvitationsGetAllowance implements MethodInterface<CoreMethods.InvitationsGetAllowance, InvitationAllowance>
{
    @Override
    public InvitationAllowance execute(RequestContext context, CoreMethods.InvitationsGetAllowance parameters)
    {
        return InvitationManager.allowance(context.getSession(), Administrators.isOperator(context.getSession()) ? null : context.requireAccount());
    }
}
