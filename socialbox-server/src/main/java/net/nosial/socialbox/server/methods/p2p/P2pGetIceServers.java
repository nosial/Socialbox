package net.nosial.socialbox.server.methods.p2p;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.P2pMethods;
import net.nosial.socialbox.objects.p2p.IceServer;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.TurnCredentials;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 120, seconds = 3600)
@RpcMethod(StandardMethod.P2P_GET_ICE_SERVERS)
public final class P2pGetIceServers implements MethodInterface<P2pMethods.P2pGetIceServers, List<IceServer>>
{
    @Override
    public List<IceServer> execute(RequestContext context, P2pMethods.P2pGetIceServers parameters)
    {
        return TurnCredentials.iceServers(context.requireAccount().uuid());
    }
}
