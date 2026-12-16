package net.nosial.socialbox.server.methods.blocks;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.contacts.RelationshipPage;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.BLOCKS_LIST)
public final class BlocksList implements MethodInterface<CoreMethods.BlocksList, RelationshipPage>
{
    @Override
    public RelationshipPage execute(RequestContext context, CoreMethods.BlocksList parameters)
    {
        return RelationshipManager.list(context.requireAccount(), true, parameters.after() == null ? -1 : parameters.after(),
                Configuration.getLimitsConfiguration().pageSize(parameters.limit()));
    }
}
