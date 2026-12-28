package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.PushWakes;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SESSIONS_SET_PUSH)
@RateLimit(scope = RateLimitScope.SESSION, permits = 10, seconds = 60)
public final class SessionsSetPush implements MethodInterface<CoreMethods.SessionsSetPush, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SessionsSetPush parameters)
    {
        if(parameters.endpoint() != null)
        {
            PushWakes.requireEndpoint(parameters.endpoint());
        }

        SessionManager.setPush(context.getSession(), parameters.endpoint());
        return true;
    }
}
