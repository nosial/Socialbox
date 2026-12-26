package net.nosial.socialbox.server.methods.bots;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.methods.BotsMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.PictureManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(StandardMethod.BOTS_PUT_PICTURE)
public final class BotsPutPicture implements MethodInterface<BotsMethods.BotsPutPicture, Picture>
{
    @Override
    public Picture execute(RequestContext context, BotsMethods.BotsPutPicture parameters)
    {
        if(!context.requireAccount().getAddress().isBot())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Only bots show pictures with aliases");
        }

        return PictureManager.putAlias(context.getAddress(), parameters.image());
    }
}
