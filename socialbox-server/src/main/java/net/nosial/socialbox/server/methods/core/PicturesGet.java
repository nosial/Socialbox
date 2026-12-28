package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.managers.PictureManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.SESSION, permits = 1200, seconds = 60)
@RpcMethod(value = StandardMethod.PICTURES_GET, requireAuthentication = false)
public final class PicturesGet implements MethodInterface<CoreMethods.PicturesGet, byte[]>
{
    @Override
    public byte[] execute(RequestContext context, CoreMethods.PicturesGet parameters)
    {
        FileManager.requireCaller(context.getSession());
        byte[] image = PictureManager.read(parameters.pictureUuid());
        if(image == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "No such picture");
        }

        return image;
    }
}
