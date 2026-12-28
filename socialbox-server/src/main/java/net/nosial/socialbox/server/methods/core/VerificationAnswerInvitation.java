package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InvitationManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.SESSION, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.VERIFICATION_ANSWER_INVITATION, allowedFlags = {SessionFlag.VER_INVITATION})
public final class VerificationAnswerInvitation implements MethodInterface<CoreMethods.VerificationAnswerInvitation, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.VerificationAnswerInvitation parameters)
    {
        if(!context.getSession().hasFlag(SessionFlag.VER_INVITATION))
        {
            return true;
        }

        InvitationManager.claim(context.requireAccount(), parameters.code());
        SessionManager.updateFlow(context.getSession(), SessionFlag.VER_INVITATION);
        return true;
    }
}
