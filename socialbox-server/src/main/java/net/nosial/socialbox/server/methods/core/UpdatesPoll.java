package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.updates.UpdateBatch;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.UPDATES_POLL, requireAuthentication = false)
public final class UpdatesPoll implements MethodInterface<CoreMethods.UpdatesPoll, UpdateBatch>
{
    @Override
    public UpdateBatch execute(RequestContext context, CoreMethods.UpdatesPoll parameters)
    {
        int limit = Configuration.getLimitsConfiguration().pageSize(parameters.limit());
        List<UpdateCursor> streams = parameters.streams() == null ? UpdateHub.selected(context.getSession()) : parameters.streams();
        return UpdateHub.poll(context.getSession(), streams, UpdateHub.types(context.getSession(), parameters.types()), limit,
                StandardMethod.UPDATES_POLL.getName());
    }
}
