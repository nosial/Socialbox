package net.nosial.socialbox.server.methods.proxy;

import net.nosial.socialbox.objects.methods.ProxyMethods;
import net.nosial.socialbox.objects.proxy.ProxyTicket;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.ProxyRelay;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 120, seconds = 60)
@RpcMethod(value = StandardMethod.PROXY_OPEN)
public final class ProxyOpen implements MethodInterface<ProxyMethods.ProxyOpen, ProxyTicket>
{
    @Override
    public ProxyTicket execute(RequestContext context, ProxyMethods.ProxyOpen parameters)
    {
        return ProxyRelay.open(context.getSession(), parameters.domain(), Boolean.TRUE.equals(parameters.anonymous()));
    }
}
