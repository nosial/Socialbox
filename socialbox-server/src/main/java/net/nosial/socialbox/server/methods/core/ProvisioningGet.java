package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Provisioning;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.PROVISIONING_GET, requireAuthentication = false)
public final class ProvisioningGet implements MethodInterface<CoreMethods.ProvisioningGet, byte[]>
{
    @Override
    public byte[] execute(RequestContext context, CoreMethods.ProvisioningGet parameters)
    {
        return Provisioning.take(parameters.mailbox());
    }
}
