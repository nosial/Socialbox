package net.nosial.socialbox.server.methods.management;

import java.util.List;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.server.classes.ServerStatus;
import net.nosial.socialbox.objects.management.ManagementHostKeys;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_GET_HOST_KEYS, permission = ManagementPermission.SERVER)
public final class ManagementGetHostKeys implements MethodInterface<ManagementMethods.ManagementGetHostKeys, ManagementHostKeys>
{
    @Override
    public ManagementHostKeys execute(RequestContext context, ManagementMethods.ManagementGetHostKeys parameters)
    {
        String domain = ServerStatus.requireOther(parameters.domain());
        ServerResolver resolver = Federation.getResolver();
        List<HostKeyFingerprint> known = resolver.getHostKeyStore().getPinnedKeys(domain);
        return new ManagementHostKeys(domain, known, Federation.resolveDomain(domain).getActiveKeys(System.currentTimeMillis()));
    }
}
