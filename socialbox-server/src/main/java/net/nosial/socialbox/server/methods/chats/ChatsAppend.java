package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.objects.chats.ChatInfo;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_APPEND, external = true)
public final class ChatsAppend implements MethodInterface<ChatsMethods.ChatsAppend, ChatInfo>
{
    @Override
    public ChatInfo execute(RequestContext context, ChatsMethods.ChatsAppend parameters)
    {
        return ChatManager.append(context.getSession(), parameters.chat(), parameters.entries(), parameters.picture());
    }
}
