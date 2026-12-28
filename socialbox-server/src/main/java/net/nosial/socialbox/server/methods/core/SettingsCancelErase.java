package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.AccountErasure;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(StandardMethod.SETTINGS_CANCEL_ERASE)
public final class SettingsCancelErase implements MethodInterface<CoreMethods.SettingsCancelErase, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SettingsCancelErase parameters)
    {
        return AccountErasure.cancel(context.requireAccount());
    }
}
