package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.management.ManagementBlockEntry;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.ServerBlocks;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 120, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_LIST_BLOCKS, permission = ManagementPermission.BLOCKS)
public final class ManagementListBlocks implements MethodInterface<ManagementMethods.ManagementListBlocks, Page<ManagementBlockEntry>>
{
    @Override
    public Page<ManagementBlockEntry> execute(RequestContext context, ManagementMethods.ManagementListBlocks parameters)
    {
        return ServerBlocks.list(parameters.page().number(), Configuration.getLimitsConfiguration().pageSize(parameters.page().limit()));
    }
}
