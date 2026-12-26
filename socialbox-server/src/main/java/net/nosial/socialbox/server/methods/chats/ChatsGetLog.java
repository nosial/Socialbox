package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import java.util.List;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.CHATS_GET_LOG, requireAuthentication = false)
public final class ChatsGetLog implements MethodInterface<ChatsMethods.ChatsGetLog, List<ChatEntry>>
{
    @Override
    public List<ChatEntry> execute(RequestContext context, ChatsMethods.ChatsGetLog parameters)
    {
        ChatManager.requireVisible(parameters.chat(), context.getSession().getAddress());
        return ChatManager.getLog(parameters.chat(), parameters.after() == null ? -1 : parameters.after(),
                Configuration.getLimitsConfiguration().pageSize(parameters.limit()));
    }
}
