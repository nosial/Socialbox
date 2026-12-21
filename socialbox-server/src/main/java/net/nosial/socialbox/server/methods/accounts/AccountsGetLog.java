package net.nosial.socialbox.server.methods.accounts;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.PeerResolver;
import net.nosial.socialbox.server.classes.Reach;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import java.util.List;

@RpcMethod(value = StandardMethod.ACCOUNTS_GET_LOG, requireAuthentication = false)
public final class AccountsGetLog implements MethodInterface<CoreMethods.AccountsGetLog, List<AccountLogEntry>>
{
    public static final int PAGE_SIZE = 500;
    private static final String ERROR_NO_RELAY = "Hosts can only read the account logs of this server's accounts";

    @Override
    public List<AccountLogEntry> execute(RequestContext context, CoreMethods.AccountsGetLog parameters)
    {
        if(context.isRemoteHost() && !ServerIdentity.isLocal(parameters.peer()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_NO_RELAY);
        }

        long after = parameters.after() == null ? -1 : parameters.after();
        if(context.getSession().getAccountUuid() != null && parameters.peer().equals(context.getAddress()))
        {
            return AccountLogManager.getEntries(context.getSession().getAccountUuid(), after, PAGE_SIZE);
        }

        if(ServerIdentity.isLocal(parameters.peer()))
        {
            Reach.Resolved resolved = Reach.require(context, parameters.peer(), Reach.Access.KEYS, parameters.pass(), parameters.known(), parameters.sessionKey());
            return AccountLogManager.getEntries(resolved.account().uuid(), after, PAGE_SIZE);
        }

        return PeerResolver.getAccountLog(parameters.peer(), after, PAGE_SIZE, parameters.pass(), parameters.known(), parameters.sessionKey());
    }
}
