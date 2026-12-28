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

@RateLimit(scope = RateLimitScope.NETWORK, permits = 25, seconds = 60)
@RpcMethod(value = StandardMethod.SPACES_SET_POLICY, requireAuthentication = false)
public final class SpacesSetPolicy implements MethodInterface<CoreMethods.SpacesSetPolicy, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SpacesSetPolicy parameters)
    {
        SpaceAddressInterface space = Spaces.requirePrivate(parameters.space());
        PrivateSpaceManager.requireAccess(context.getSession(), space, StandardMethod.SPACES_SET_POLICY.getName(),
                SpaceCryptography.digestPolicy(parameters.cleanup(), parameters.pictureUuid(), parameters.picture()), parameters.proof(), true);
        PrivateSpaceManager.setPolicy(space, parameters.cleanup(), parameters.pictureUuid(), parameters.picture());
        return true;
    }
}
