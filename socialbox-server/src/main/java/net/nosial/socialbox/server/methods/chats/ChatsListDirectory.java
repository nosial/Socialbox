package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.chats.ChatInfo;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.NETWORK, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_LIST_DIRECTORY, requireAuthentication = false)
public final class ChatsListDirectory implements MethodInterface<ChatsMethods.ChatsListDirectory, Page<ChatInfo>>
{
    @Override
    public Page<ChatInfo> execute(RequestContext context, ChatsMethods.ChatsListDirectory parameters)
    {
        return ChatManager.directory(parameters.query(), parameters.page().number(), Configuration.getLimitsConfiguration().pageSize(parameters.page().limit()));
    }
}
