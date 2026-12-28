package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(StandardMethod.SETTINGS_SET_REACH)
public final class SettingsSetReach implements MethodInterface<CoreMethods.SettingsSetReach, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SettingsSetReach parameters)
    {
        if(parameters.key() != null && parameters.key().length != ReachPass.LENGTH)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A reach key is 32 bytes");
        }

        if(parameters.key() == null && parameters.discoverable() == null)
        {
            return false;
        }

        AccountManager.updateReach(context.requireAccount().uuid(), parameters.key(), parameters.discoverable());
        return true;
    }
}
