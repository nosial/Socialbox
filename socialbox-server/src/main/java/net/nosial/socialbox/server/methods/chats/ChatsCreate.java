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

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 25, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_CREATE, external = true)
public final class ChatsCreate implements MethodInterface<ChatsMethods.ChatsCreate, ChatInfo>
{
    @Override
    public ChatInfo execute(RequestContext context, ChatsMethods.ChatsCreate parameters)
    {
        return ChatManager.create(context.getSession(), parameters.entry());
    }
}
