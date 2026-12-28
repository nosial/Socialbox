package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.NETWORK, permits = 150, seconds = 60)
@RpcMethod(value = StandardMethod.SPACES_PUT_KEYS, requireAuthentication = false)
public final class SpacesPutKeys implements MethodInterface<CoreMethods.SpacesPutKeys, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SpacesPutKeys parameters)
    {
        SpaceAddressInterface space = Spaces.requirePrivate(parameters.space());
        PrivateSpaceManager.requireAccess(context.getSession(), space, StandardMethod.SPACES_PUT_KEYS.getName(), SpaceCryptography.digestPutKeys(
                parameters.keysUuid(), parameters.epoch(), parameters.base(), parameters.slots()), parameters.proof(), true);
        PrivateSpaceManager.putKeys(space, parameters.keysUuid(), parameters.epoch(), parameters.base(), parameters.slots());
        return true;
    }
}
