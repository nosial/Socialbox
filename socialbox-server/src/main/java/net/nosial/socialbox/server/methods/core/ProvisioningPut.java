package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Provisioning;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.NETWORK, permits = 20, seconds = 3600)
@RpcMethod(value = StandardMethod.PROVISIONING_PUT, requireAuthentication = false)
public final class ProvisioningPut implements MethodInterface<CoreMethods.ProvisioningPut, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.ProvisioningPut parameters)
    {
        Provisioning.put(parameters.mailbox(), parameters.value());
        return true;
    }
}
