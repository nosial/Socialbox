package net.nosial.socialbox.server.methods.notifications;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Notifications;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.UUID;
import java.util.List;

@RpcMethod(value = StandardMethod.NOTIFICATIONS_LIST_MUTED, external = true)
public final class NotificationsListMuted implements MethodInterface<CoreMethods.NotificationsListMuted, List<UUID>>
{
    @Override
    public List<UUID> execute(RequestContext context, CoreMethods.NotificationsListMuted parameters)
    {
        NotificationsMute.requireThreads(parameters.threadUuids());
        NotificationsMute.requireAccount(context);
        return Notifications.getMuted(context.getAddress(), parameters.threadUuids());
    }
}
