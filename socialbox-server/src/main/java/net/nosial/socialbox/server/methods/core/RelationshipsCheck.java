package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.contacts.GrantCheck;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.NETWORK, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.RELATIONSHIPS_CHECK, requireAuthentication = false)
public final class RelationshipsCheck implements MethodInterface<CoreMethods.RelationshipsCheck, GrantCheck>
{
    @Override
    public GrantCheck execute(RequestContext context, CoreMethods.RelationshipsCheck parameters)
    {
        return RelationshipManager.check(parameters.grant());
    }
}
