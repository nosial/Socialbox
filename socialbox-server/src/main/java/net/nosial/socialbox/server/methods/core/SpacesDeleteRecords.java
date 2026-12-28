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
@RpcMethod(value = StandardMethod.SPACES_DELETE_RECORDS, requireAuthentication = false)
public final class SpacesDeleteRecords implements MethodInterface<CoreMethods.SpacesDeleteRecords, Integer>
{
    @Override
    public Integer execute(RequestContext context, CoreMethods.SpacesDeleteRecords parameters)
    {
        SpaceAddressInterface space = Spaces.requirePrivate(parameters.space());
        PrivateSpaceManager.requireAccess(context.getSession(), space, StandardMethod.SPACES_DELETE_RECORDS.getName(),
                SpaceCryptography.digestPurge(parameters.recordUuids()), parameters.proof(), true);
        return PrivateSpaceManager.purge(space, parameters.recordUuids());
    }
}
