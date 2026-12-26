package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.JoinRequests;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_DELETE_REQUEST, external = true)
public final class ChatsDeleteRequest implements MethodInterface<ChatsMethods.ChatsDeleteRequest, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ChatsMethods.ChatsDeleteRequest parameters)
    {
        return JoinRequests.dismiss(parameters.chat(), ChatManager.require(parameters.chat()), context.getAddress(), parameters.address());
    }
}
