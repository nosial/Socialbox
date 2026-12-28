package net.nosial.socialbox.server.methods.notifications;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Notifications;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.UUID;
import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 750, seconds = 60)
@RpcMethod(value = StandardMethod.NOTIFICATIONS_MUTE, external = true)
public final class NotificationsMute implements MethodInterface<CoreMethods.NotificationsMute, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.NotificationsMute parameters)
    {
        requireThreads(parameters.threadUuids());
        requireAccount(context);
        Notifications.setMuted(context.getAddress(), parameters.threadUuids(), parameters.muted());
        return true;
    }

    /**
     * Checks a list of thread ids.
     *
     * @param threadUuids The thread ids.
     */
    static void requireThreads(List<UUID> threadUuids)
    {
        if(threadUuids.size() > ProtocolConstant.NOTIFICATIONS_MAX_BATCH.getValue() ||
                threadUuids.stream().anyMatch(threadUuid -> !Uuids.isValid(threadUuid)))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Thread ids are 16 bytes, at most notifications_max_batch");
        }
    }

    /**
     * Checks that the caller is an account, because hosts receive no notifications.
     *
     * @param context The request.
     */
    static void requireAccount(RequestContext context)
    {
        if(context.getAddress() == null || context.isHost())
        {
            throw new SocialboxException(StandardError.METHOD_NOT_ALLOWED, "Only accounts receive notifications");
        }
    }
}
