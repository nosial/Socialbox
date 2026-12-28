package net.nosial.socialbox.server.methods.invitations;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.accounts.InvitationCreated;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.managers.InvitationManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.INVITATIONS_CREATE, operator = true)
public final class InvitationsCreate implements MethodInterface<CoreMethods.InvitationsCreate, InvitationCreated>
{
    @Override
    public InvitationCreated execute(RequestContext context, CoreMethods.InvitationsCreate parameters)
    {
        return InvitationManager.create(context.getSession(), Administrators.isOperator(context.getSession()) ? null : context.requireAccount(),
                parameters.maxUses(), parameters.expires());
    }
}
