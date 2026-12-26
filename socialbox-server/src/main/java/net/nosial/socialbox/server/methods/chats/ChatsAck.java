package net.nosial.socialbox.server.methods.chats;

import net.nosial.socialbox.objects.methods.ChatsMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.CHATS_ACK)
public final class ChatsAck implements MethodInterface<ChatsMethods.ChatsAck, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ChatsMethods.ChatsAck parameters)
    {
        DirectChatManager.ack(context.getSession().getDeviceUuid(), context.requireAccount().uuid(), parameters.position());
        return true;
    }
}
