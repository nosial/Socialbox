package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import java.util.List;
import net.nosial.socialbox.objects.chats.DirectChatInfo;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_LIST_DIRECT)
public final class ChatsListDirect implements MethodInterface<ChatsMethods.ChatsListDirect, List<DirectChatInfo>>
{
    @Override
    public List<DirectChatInfo> execute(RequestContext context, ChatsMethods.ChatsListDirect parameters)
    {
        return DirectChatManager.list(context.requireAccount().uuid());
    }
}
