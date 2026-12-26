package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.objects.chats.ChatInfo;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.CHATS_RESOLVE, requireAuthentication = false)
public final class ChatsResolve implements MethodInterface<ChatsMethods.ChatsResolve, ChatInfo>
{
    @Override
    public ChatInfo execute(RequestContext context, ChatsMethods.ChatsResolve parameters)
    {
        ChatManager.requireVisible(parameters.chat(), context.getSession().getAddress());
        return ChatManager.info(parameters.chat());
    }
}
