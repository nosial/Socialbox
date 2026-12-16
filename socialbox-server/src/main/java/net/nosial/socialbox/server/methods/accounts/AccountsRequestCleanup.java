package net.nosial.socialbox.server.methods.accounts;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.CleanupResult;
import net.nosial.socialbox.enums.CleanupScope;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Cleanup;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 6, seconds = 600)
@RpcMethod(value = StandardMethod.ACCOUNTS_REQUEST_CLEANUP)
public final class AccountsRequestCleanup implements MethodInterface<CoreMethods.AccountsRequestCleanup, CleanupResult>
{
    @Override
    public CleanupResult execute(RequestContext context, CoreMethods.AccountsRequestCleanup parameters)
    {
        List<CleanupScope> scopes = parameters.scopes() == null || parameters.scopes().isEmpty() ? CleanupScope.known() :
                parameters.scopes().stream().filter(scope -> scope != null && scope != CleanupScope.UNKNOWN).distinct().toList();
        return Cleanup.account(context.requireAccount(), scopes);
    }
}
