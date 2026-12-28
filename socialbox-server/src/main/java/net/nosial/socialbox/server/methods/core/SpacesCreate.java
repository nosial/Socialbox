package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.NETWORK, permits = 25, seconds = 60)
@RpcMethod(value = StandardMethod.SPACES_CREATE, requireAuthentication = false)
public final class SpacesCreate implements MethodInterface<CoreMethods.SpacesCreate, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SpacesCreate parameters)
    {
        if(!Configuration.getLimitsConfiguration().getFlag(ServerProperty.PRIVATE_SPACES))
        {
            throw new SocialboxException(StandardError.FEATURE_DISABLED, "This server hosts no private spaces");
        }

        PrivateSpaceManager.create(context.getSession(), Spaces.requirePrivate(parameters.space()), parameters.nonce(), parameters.accessKey(),
                parameters.adminKey(), parameters.ownerKey(), parameters.proof());
        return true;
    }
}
