package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RateLimit(scope = RateLimitScope.SESSION, permits = 1500, seconds = 60)
@RpcMethod(value = StandardMethod.SPACES_PUT_RECORDS, requireAuthentication = false)
public final class SpacesPutRecords implements MethodInterface<CoreMethods.SpacesPutRecords, List<SealedRecord>>
{
    @Override
    public List<SealedRecord> execute(RequestContext context, CoreMethods.SpacesPutRecords parameters)
    {
        SpaceAddressInterface space = Spaces.requirePrivate(parameters.space());
        PrivateSpaceManager.requireAccess(context.getSession(), space, StandardMethod.SPACES_PUT_RECORDS.getName(),
                SpaceCryptography.digestPut(parameters.records()), parameters.proof(), false);
        List<SealedRecord> stored = PrivateSpaceManager.put(space, parameters.records(), context.getSession().getDeviceUuid(),
                RateLimiter.networkKey(context.getRemoteAddress()));
        return stored;
    }
}
