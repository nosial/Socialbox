package net.nosial.socialbox.server.methods.management;

import java.util.stream.Collectors;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.classes.ServerStatus;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_ACCEPT_HOST_KEYS, permission = ManagementPermission.SERVER)
public final class ManagementAcceptHostKeys implements MethodInterface<ManagementMethods.ManagementAcceptHostKeys, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementAcceptHostKeys parameters)
    {
        return DatabaseConnection.inTransaction(() -> this.change(context, parameters));
    }

    /**
     * Accepts the keys and records it in the audit log.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return True once accepted.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS without keys or with too many, CONFLICT if they cannot be
     * accepted.
     */
    private boolean change(RequestContext context, ManagementMethods.ManagementAcceptHostKeys parameters)
    {
        String domain = ServerStatus.requireOther(parameters.domain());
        if(parameters.keys().isEmpty() || parameters.keys().size() > ManagementMethods.MAX_HOST_KEYS)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Name every key the domain publishes");
        }

        try
        {
            Federation.acceptHostKeys(domain, parameters.keys());
        }
        catch(VerificationException e)
        {
            throw new SocialboxException(StandardError.CONFLICT, e.getMessage(), e);
        }

        Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_ACCEPT_HOST_KEYS.getName(), PeerAddress.host(domain).toString(),
                parameters.keys().stream().map(HostKeyFingerprint::toString).collect(Collectors.joining(" ")));
        return true;
    }
}
