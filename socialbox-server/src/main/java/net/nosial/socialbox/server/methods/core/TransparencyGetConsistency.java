package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import java.util.List;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.TransparencyLog;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.TRANSPARENCY_GET_CONSISTENCY, requireAuthentication = false)
public final class TransparencyGetConsistency implements MethodInterface<CoreMethods.TransparencyGetConsistency, List<byte[]>>
{
    @Override
    public List<byte[]> execute(RequestContext context, CoreMethods.TransparencyGetConsistency parameters)
    {
        return TransparencyLog.consistency(parameters.from(), parameters.to());
    }
}
