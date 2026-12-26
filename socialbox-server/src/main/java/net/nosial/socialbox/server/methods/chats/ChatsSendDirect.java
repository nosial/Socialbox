package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.objects.chats.DirectChatResult;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 3000, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_SEND_DIRECT)
public final class ChatsSendDirect implements MethodInterface<ChatsMethods.ChatsSendDirect, List<DirectChatResult>>
{
    @Override
    public List<DirectChatResult> execute(RequestContext context, ChatsMethods.ChatsSendDirect parameters)
    {
        return DirectChatManager.send(context.requireAccount(), parameters.envelopes());
    }
}
