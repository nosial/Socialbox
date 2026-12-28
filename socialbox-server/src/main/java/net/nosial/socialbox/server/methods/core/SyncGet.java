package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.SyncManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.SYNC_GET)
public final class SyncGet implements MethodInterface<CoreMethods.SyncGet, List<SyncRecord>>
{
    @Override
    public List<SyncRecord> execute(RequestContext context, CoreMethods.SyncGet parameters)
    {
        if(parameters.recordIds().size() > ProtocolConstant.SYNC_MAX_BATCH.getInt())
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "A syncGet asks for at most sync_max_batch records");
        }

        return SyncManager.get(context.requireAccount().uuid(), parameters.recordIds());
    }
}
