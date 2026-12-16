package net.nosial.socialbox.server.methods.accounts;

import net.nosial.socialbox.objects.methods.CoreMethods;
import java.util.List;
import net.nosial.socialbox.objects.UsageEntry;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Usage;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.ACCOUNTS_GET_USAGE, external = true)
public final class AccountsGetUsage implements MethodInterface<CoreMethods.AccountsGetUsage, List<UsageEntry>>
{
    @Override
    public List<UsageEntry> execute(RequestContext context, CoreMethods.AccountsGetUsage parameters)
    {
        if(context.getSession().getAccountUuid() != null)
        {
            return Usage.local(context.getSession().getAccountUuid(), context.getAddress());
        }

        return Usage.owned(context.getAddress());
    }
}
