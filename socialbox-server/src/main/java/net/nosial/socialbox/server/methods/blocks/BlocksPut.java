package net.nosial.socialbox.server.methods.blocks;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.BLOCKS_PUT)
public final class BlocksPut implements MethodInterface<CoreMethods.BlocksPut, RelationshipHead>
{
    @Override
    public RelationshipHead execute(RequestContext context, CoreMethods.BlocksPut parameters)
    {
        if(parameters.entry().type() == null || !parameters.entry().type().isBlockList())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The block list takes blocks and unblocks");
        }

        return RelationshipManager.append(context.requireAccount(), context.getSession().getIdentityKey(), parameters.entry());
    }
}
