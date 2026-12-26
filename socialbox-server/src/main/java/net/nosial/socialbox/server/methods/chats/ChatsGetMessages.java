package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.CHATS_GET_MESSAGES, requireAuthentication = false)
public final class ChatsGetMessages implements MethodInterface<ChatsMethods.ChatsGetMessages, List<ChatMessageView>>
{
    @Override
    public List<ChatMessageView> execute(RequestContext context, ChatsMethods.ChatsGetMessages parameters)
    {
        return ChatManager.messages(parameters.chat(), parameters.messageUuids(), context.getSession().getAddress());
    }
}
