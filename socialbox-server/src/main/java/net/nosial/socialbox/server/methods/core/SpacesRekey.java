package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.NETWORK, permits = 75, seconds = 60)
@RpcMethod(value = StandardMethod.SPACES_REKEY, requireAuthentication = false)
public final class SpacesRekey implements MethodInterface<CoreMethods.SpacesRekey, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SpacesRekey parameters)
    {
        SpaceAddressInterface space = Spaces.requirePrivate(parameters.space());
        PrivateSpaceManager.requireAccess(context.getSession(), space, StandardMethod.SPACES_REKEY.getName(),
                SpaceCryptography.digestRekey(parameters.epoch(), parameters.accessKey(), parameters.adminKey(), parameters.keysUuid(),
                        parameters.seen(), parameters.records()), parameters.proof(), true);
        PrivateSpaceManager.rekey(space, parameters, context.getSession().getDeviceUuid());
        return true;
    }
}
