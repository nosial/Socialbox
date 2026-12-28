package net.nosial.socialbox.server.methods.invitations;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.accounts.Invitation;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InvitationManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.INVITATIONS_LIST, operator = true)
public final class InvitationsList implements MethodInterface<CoreMethods.InvitationsList, List<Invitation>>
{
    @Override
    public List<Invitation> execute(RequestContext context, CoreMethods.InvitationsList parameters)
    {
        return InvitationManager.list(context.getSession().getAccountUuid());
    }
}
