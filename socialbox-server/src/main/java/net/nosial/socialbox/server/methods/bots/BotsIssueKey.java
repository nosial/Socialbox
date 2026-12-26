package net.nosial.socialbox.server.methods.bots;

import net.nosial.socialbox.objects.methods.BotsMethods;
import net.nosial.socialbox.objects.bots.BotKey;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.managers.BotManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.BOTS_ISSUE_KEY, operator = true)
public final class BotsIssueKey implements MethodInterface<BotsMethods.BotsIssueKey, BotKey>
{
    @Override
    public BotKey execute(RequestContext context, BotsMethods.BotsIssueKey parameters)
    {
        return BotManager.issueKey(Administrators.isOperator(context.getSession()) ? null : context.requireAccount(), parameters.bot());
    }
}
