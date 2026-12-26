package net.nosial.socialbox.server.methods.accounts;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.server.classes.Reach;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.DOMAIN, permits = 30000, seconds = 60)
@RpcMethod(value = StandardMethod.ACCOUNTS_GET_STANDING, requireAuthentication = false)
public final class AccountsGetStanding implements MethodInterface<CoreMethods.AccountsGetStanding, Standing>
{
    private static final String ERROR_NOT_LOCAL = "This server only vouches for its own accounts";
    private static final String ERROR_SESSION_KEY = "Only the account itself and a server the session visited may ask about a session key";

    @Override
    public Standing execute(RequestContext context, CoreMethods.AccountsGetStanding parameters)
    {
        if(!ServerIdentity.isLocal(parameters.peer()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_LOCAL);
        }

        boolean owner = parameters.peer().equals(context.getAddress()) && !context.isHost();
        if(parameters.sessionKey() != null && !owner && (!context.isHost() || parameters.visit() == null || !parameters.visit().admits(parameters.peer(),
                parameters.sessionKey(), context.getAddress().domain(), System.currentTimeMillis())))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_SESSION_KEY);
        }

        AccountRow peer = parameters.peer().isHost() ? null : AccountManager.getAccountByUsername(parameters.peer().username());
        boolean visible = peer != null && Reach.of(context.getSession(), peer, parameters.pass(), parameters.known(), parameters.sessionKey()).includes(Reach.Access.KEYS)
                && (parameters.sessionKey() == null || AccountLogManager.getState(peer).getSession(parameters.sessionKey()) != null);
        return Federation.issueStanding(parameters.peer(), parameters.sessionKey(), visible);
    }
}
