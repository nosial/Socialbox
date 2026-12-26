package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.spaces.JoinRequest;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.JoinRequests;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_LIST_REQUESTS, external = true)
public final class ChatsListRequests implements MethodInterface<ChatsMethods.ChatsListRequests, Page<JoinRequest>>
{
    @Override
    public Page<JoinRequest> execute(RequestContext context, ChatsMethods.ChatsListRequests parameters)
    {
        int page = parameters.page() == null ? 1 : Math.max(1, parameters.page());
        return JoinRequests.list(parameters.chat(), ChatManager.require(parameters.chat()), context.getAddress(), page, 100);
    }
}
