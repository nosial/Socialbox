package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_CLOSE_DIRECT)
public final class ChatsCloseDirect implements MethodInterface<ChatsMethods.ChatsCloseDirect, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ChatsMethods.ChatsCloseDirect parameters)
    {
        return DirectChatManager.close(context.requireAccount().uuid(), parameters.chatUuid());
    }
}
