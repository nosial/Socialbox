package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import java.util.List;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.CHATS_LIST_HISTORY, requireAuthentication = false)
public final class ChatsListHistory implements MethodInterface<ChatsMethods.ChatsListHistory, List<ChatMessageView>>
{
    @Override
    public List<ChatMessageView> execute(RequestContext context, ChatsMethods.ChatsListHistory parameters)
    {
        int limit = Configuration.getLimitsConfiguration().pageSize(parameters.limit());
        return ChatManager.history(parameters.chat(), context.getSession().getAddress(), parameters.before(), parameters.after() == null ? 0 :
                parameters.after(), limit);
    }
}
