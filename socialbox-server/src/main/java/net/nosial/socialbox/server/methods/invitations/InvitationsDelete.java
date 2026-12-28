package net.nosial.socialbox.server.methods.invitations;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InvitationManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.INVITATIONS_DELETE, operator = true)
public final class InvitationsDelete implements MethodInterface<CoreMethods.InvitationsDelete, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.InvitationsDelete parameters)
    {
        return InvitationManager.delete(context.getSession().getAccountUuid(), parameters.invitationUuid());
    }
}
