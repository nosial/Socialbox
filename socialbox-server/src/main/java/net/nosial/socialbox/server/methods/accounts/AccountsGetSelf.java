package net.nosial.socialbox.server.methods.accounts;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.PeerResolver;
import net.nosial.socialbox.server.classes.Reach;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.ACCOUNTS_GET_SELF, external = true, operator = true, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED, SessionFlag.AUTHENTICATION_REQUIRED})
public final class AccountsGetSelf implements MethodInterface<CoreMethods.AccountsGetSelf, Peer>
{
    @Override
    public Peer execute(RequestContext context, CoreMethods.AccountsGetSelf parameters)
    {
        if(Administrators.isOperator(context.getSession()))
        {
            return PeerResolver.resolvePeer(context, context.getAddress(), null);
        }

        if(context.getSession().getAccountUuid() == null)
        {
            return new Peer(context.getAddress(), null, List.of(), List.of(), context.getSession().getCreated(), null, null);
        }

        // An unauthenticated claim of an existing account proves nothing yet, so show it what anyone may see
        return PeerResolver.toPeer(context.requireAccount(), context.getSession().hasFlag(SessionFlag.AUTHENTICATION_REQUIRED) ? Reach.Access.PUBLIC : Reach.Access.OWNER);
    }
}
