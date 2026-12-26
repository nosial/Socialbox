package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 3000, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_SEND, external = true)
public final class ChatsSend implements MethodInterface<ChatsMethods.ChatsSend, ChatMessageView>
{
    @Override
    public ChatMessageView execute(RequestContext context, ChatsMethods.ChatsSend parameters)
    {
        return ChatManager.send(context.getSession(), parameters.chat(), parameters.message(), parameters.content());
    }
}
