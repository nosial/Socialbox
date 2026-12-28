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

@RateLimit(scope = RateLimitScope.NETWORK, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.SPACES_DELETE, requireAuthentication = false)
public final class SpacesDelete implements MethodInterface<CoreMethods.SpacesDelete, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SpacesDelete parameters)
    {
        SpaceAddressInterface space = Spaces.requirePrivate(parameters.space());
        PrivateSpaceManager.requireOwner(context.getSession(), space, StandardMethod.SPACES_DELETE.getName(),
                SpaceCryptography.digestDelete(space.toString()), parameters.proof());
        return PrivateSpaceManager.delete(space);
    }
}
