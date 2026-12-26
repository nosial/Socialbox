package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.enums.spaces.SpaceJoin;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.JoinRequests;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.CHATS_REQUEST_JOIN, external = true)
public final class ChatsRequestJoin implements MethodInterface<ChatsMethods.ChatsRequestJoin, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ChatsMethods.ChatsRequestJoin parameters)
    {
        if(context.getAddress() == null || context.isHost())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Only accounts ask to join");
        }

        ChatState state = ChatManager.require(parameters.chat());
        JoinRequests.request(parameters.chat(), state, state.getSettings().join() == SpaceJoin.INVITE, context.getAddress(), parameters.note(),
                NotificationCategory.CHAT_REQUEST, state.getSettings().title());
        return true;
    }
}
