package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 120, seconds = 60)
@RpcMethod(StandardMethod.RELATIONSHIPS_IMPORT)
public final class RelationshipsImport implements MethodInterface<CoreMethods.RelationshipsImport, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.RelationshipsImport parameters)
    {
        RelationshipManager.importEntries(context.requireAccount(), parameters.entries(), parameters.salt());
        return true;
    }
}
