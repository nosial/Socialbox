package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.updates.UpdateBatch;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.classes.rpc.SessionRpc;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.UPDATES_SUBSCRIBE, requireAuthentication = false)
public final class UpdatesSubscribe implements MethodInterface<CoreMethods.UpdatesSubscribe, UpdateBatch>
{
    @Override
    public UpdateBatch execute(RequestContext context, CoreMethods.UpdatesSubscribe parameters)
    {
        SessionRpc rpc = SessionRpc.of(context.getSession());
        rpc.listen(context, parameters.listener());
        if(parameters.streams() != null && parameters.streams().isEmpty())
        {
            // Subscribing would end an opt-out, so the defaults are left to UpdateHub.autoSubscribe, which keeps it
            return new UpdateBatch(List.of());
        }

        List<UpdateCursor> streams = parameters.streams() == null ? UpdateHub.selected(context.getSession()) : parameters.streams();
        return UpdateHub.subscribe(context.getSession(), rpc, streams, UpdateHub.types(context.getSession(), parameters.types()),
                StandardMethod.UPDATES_SUBSCRIBE.getName());
    }
}
