package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.CHATS_LIST_CHANGES, requireAuthentication = false)
public final class ChatsListChanges implements MethodInterface<ChatsMethods.ChatsListChanges, List<ChatChanges>>
{
    @Override
    public List<ChatChanges> execute(RequestContext context, ChatsMethods.ChatsListChanges parameters)
    {
        int limit = Configuration.getLimitsConfiguration().pageSize(parameters.limit());
        return ChatManager.changes(parameters.cursors(), context.getSession().getAddress(), limit);
    }
}
