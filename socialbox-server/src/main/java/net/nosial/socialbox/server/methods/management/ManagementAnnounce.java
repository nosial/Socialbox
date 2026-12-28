package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.Announcements;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_ANNOUNCE, permission = ManagementPermission.SERVER, requires = FunctionSet.INBOX)
public final class ManagementAnnounce implements MethodInterface<ManagementMethods.ManagementAnnounce, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementAnnounce parameters)
    {
        if(parameters.title().isBlank() || parameters.text().isBlank())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "An announcement has a title and a text");
        }

        Announcements.send(parameters.title().strip(), parameters.text().strip(), () -> Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_ANNOUNCE.getName(), PeerAddress.host(ServerIdentity.getDomain()).toString(),
                parameters.title().strip()));
        return true;
    }
}
