package net.nosial.socialbox.server.methods.bots;

import net.nosial.socialbox.objects.methods.BotsMethods;
import net.nosial.socialbox.objects.bots.BotProfile;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.managers.BotManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.BOTS_SET_COMMANDS, operator = true)
public final class BotsSetCommands implements MethodInterface<BotsMethods.BotsSetCommands, BotProfile>
{
    @Override
    public BotProfile execute(RequestContext context, BotsMethods.BotsSetCommands parameters)
    {
        return BotManager.setCommands(Administrators.isOperator(context.getSession()) ? null : context.requireAccount(), parameters.bot(), parameters.commands());
    }
}
