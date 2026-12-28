package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ProfileNotices;
import net.nosial.socialbox.server.classes.managers.PictureManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(StandardMethod.SETTINGS_DELETE_PICTURE)
public final class SettingsDeletePicture implements MethodInterface<CoreMethods.SettingsDeletePicture, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SettingsDeletePicture parameters)
    {
        return DatabaseConnection.inTransaction(() ->
        {
            boolean deleted = PictureManager.clear(context.getAddress().toString());
            if(deleted)
            {
                ProfileNotices.changed(context.requireAccount().uuid(), PrivacyState.PUBLIC);
            }

            return deleted;
        });
    }
}
