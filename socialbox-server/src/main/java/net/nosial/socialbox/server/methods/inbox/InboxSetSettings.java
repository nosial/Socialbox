package net.nosial.socialbox.server.methods.inbox;

import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.EventJournal;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 75, seconds = 60)
@RpcMethod(value = StandardMethod.INBOX_SET_SETTINGS)
public final class InboxSetSettings implements MethodInterface<InboxMethods.InboxSetSettings, InboxSettings>
{
    @Override
    public InboxSettings execute(RequestContext context, InboxMethods.InboxSetSettings parameters)
    {
        AccountRow peer = context.requireAccount();
        InboxSettings settings = new InboxSettings(parameters.message(), parameters.share(), parameters.invitation(), parameters.notification(),
                parameters.retention() == null ? InboxManager.getSettings(peer.uuid()).retention() : parameters.retention(),
                parameters.bots() == null ? InboxManager.getSettings(peer.uuid()).bots() : parameters.bots());
        InboxSettings stored = InboxManager.setSettings(peer.uuid(), settings);
        EventJournal.publish(peer.uuid(), EventType.INBOX_SETTINGS, stored);
        return stored;
    }
}
