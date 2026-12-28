package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.PeerResolver;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.DOMAIN, permits = 30000, seconds = 60)
@RpcMethod(value = StandardMethod.PEERS_RESOLVE, requireAuthentication = false)
public final class PeersResolve implements MethodInterface<CoreMethods.PeersResolve, Peer>
{
    private static final String ERROR_NO_RELAY = "Hosts can only resolve this server's peers";

    @Override
    public Peer execute(RequestContext context, CoreMethods.PeersResolve parameters)
    {
        if(context.isRemoteHost() && !ServerIdentity.isLocal(parameters.peer()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_NO_RELAY);
        }

        return PeerResolver.resolvePeer(context, parameters.peer(), parameters.pass());
    }
}
