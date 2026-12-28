package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SESSIONS_REFILL, requireAuthentication = false)
@RateLimit(scope = RateLimitScope.SESSION, permits = 30, seconds = 60)
public final class SessionsRefill implements MethodInterface<CoreMethods.SessionsRefill, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SessionsRefill parameters)
    {
        RateLimiter.refill(context, parameters.solution());
        return true;
    }
}
