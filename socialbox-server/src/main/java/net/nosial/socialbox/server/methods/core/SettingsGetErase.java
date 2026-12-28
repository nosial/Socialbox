package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.AccountErasure;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(StandardMethod.SETTINGS_GET_ERASE)
public final class SettingsGetErase implements MethodInterface<CoreMethods.SettingsGetErase, Long>
{
    @Override
    public Long execute(RequestContext context, CoreMethods.SettingsGetErase parameters)
    {
        return AccountErasure.pending(context.requireAccount().uuid());
    }
}
