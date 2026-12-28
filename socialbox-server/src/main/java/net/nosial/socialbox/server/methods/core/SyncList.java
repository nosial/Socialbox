package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.SyncManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SYNC_LIST)
public final class SyncList implements MethodInterface<CoreMethods.SyncList, CursorPage<SyncRecord>>
{
    @Override
    public CursorPage<SyncRecord> execute(RequestContext context, CoreMethods.SyncList parameters)
    {
        long after = parameters.after() == null ? 0 : parameters.after();
        SyncManager.ack(context.getSession().getDeviceUuid(), context.requireAccount().uuid(), after);
        return SyncManager.list(context.requireAccount().uuid(), after, Configuration.getLimitsConfiguration().pageSize(parameters.limit()));
    }
}
