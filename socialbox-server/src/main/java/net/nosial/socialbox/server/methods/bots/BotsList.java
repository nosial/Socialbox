package net.nosial.socialbox.server.methods.bots;

import net.nosial.socialbox.objects.methods.BotsMethods;
import java.util.List;
import net.nosial.socialbox.objects.bots.BotInfo;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.managers.BotManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.BOTS_LIST, operator = true)
public final class BotsList implements MethodInterface<BotsMethods.BotsList, List<BotInfo>>
{
    @Override
    public List<BotInfo> execute(RequestContext context, BotsMethods.BotsList parameters)
    {
        return BotManager.list(Administrators.isOperator(context.getSession()) ? null : context.requireAccount());
    }
}
