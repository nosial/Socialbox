package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.CHATS_LIST_MEMBERS, requireAuthentication = false)
public final class ChatsListMembers implements MethodInterface<ChatsMethods.ChatsListMembers, Page<PeerAddress>>
{
    @Override
    public Page<PeerAddress> execute(RequestContext context, ChatsMethods.ChatsListMembers parameters)
    {
        ChatManager.requireVisible(parameters.chat(), context.getSession().getAddress());
        return ChatManager.members(parameters.chat(), parameters.page().number(), Configuration.getLimitsConfiguration().pageSize(parameters.page().limit()));
    }
}
