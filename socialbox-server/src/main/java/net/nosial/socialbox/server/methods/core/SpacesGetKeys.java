package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.spaces.SpaceKeys;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.NETWORK, permits = 600, seconds = 60)
@RpcMethod(value = StandardMethod.SPACES_GET_KEYS, requireAuthentication = false)
public final class SpacesGetKeys implements MethodInterface<CoreMethods.SpacesGetKeys, SpaceKeys>
{
    @Override
    public SpaceKeys execute(RequestContext context, CoreMethods.SpacesGetKeys parameters)
    {
        SpaceAddressInterface space = Spaces.requirePrivate(parameters.space());
        return PrivateSpaceManager.getKeys(context.getSession(), space, parameters.epoch(), parameters.tags(), parameters.proof());
    }
}
