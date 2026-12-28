package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.BotManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_TRANSFER_BOT, permission = ManagementPermission.ACCOUNTS, requires = FunctionSet.BOTS)
public final class ManagementTransferBot implements MethodInterface<ManagementMethods.ManagementTransferBot, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementTransferBot parameters)
    {
        AccountRow bot = Administrators.requireTarget(context.getSession(), parameters.bot());
        boolean host = parameters.owner() != null && parameters.owner().isHost() && ServerIdentity.isLocal(parameters.owner());
        if(host && !(Configuration.getManagementConfiguration().hostSignIn() && Configuration.getManagementConfiguration().hostBots()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "This server's host owns no bots");
        }

        AccountRow owner = host ? null : Administrators.requireAccount(parameters.owner());
        BotManager.transfer(bot, owner, () -> Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_TRANSFER_BOT.getName(), bot.getAddress().toString(),
                parameters.owner().toString(), parameters.reason()));
        return true;
    }
}
