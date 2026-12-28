package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.transparency.TransparencyHead;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.TransparencyHeads;
import net.nosial.socialbox.server.classes.TransparencyLog;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.Locale;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.TRANSPARENCY_GET_HEAD, requireAuthentication = false)
public final class TransparencyGetHead implements MethodInterface<CoreMethods.TransparencyGetHead, TransparencyHead>
{
    @Override
    public TransparencyHead execute(RequestContext context, CoreMethods.TransparencyGetHead parameters)
    {
        String domain = parameters.domain() == null ? ServerIdentity.getDomain() : parameters.domain().toLowerCase(Locale.ROOT);
        if(ServerIdentity.getDomain().equals(domain))
        {
            return TransparencyLog.head();
        }

        PeerAddress caller = context.getAddress();
        if(!Validate.domain(domain))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Not a domain");
        }

        if(caller == null || context.isHost() || (!ServerIdentity.isLocal(caller) && !domain.equals(caller.domain())))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Another domain's head is given to its own accounts and to this server's");
        }

        return TransparencyHeads.get(domain);
    }
}
