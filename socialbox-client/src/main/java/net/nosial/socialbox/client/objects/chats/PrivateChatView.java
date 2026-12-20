package net.nosial.socialbox.client.objects.chats;

import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;

import java.util.List;
import java.util.Map;

/**
 * A private group chat as its members see it. It holds the state its sealed log replays to, the messages the rules
 * allow, folded (edits, deletions, reactions), with the service messages its members' signed log entries make among them,
 * oldest first.
 *
 * @param state The state.
 * @param messages The messages.
 * @param services What each service message says, by its position.
 */
public record PrivateChatView(ChatState state, List<ChatMessageView> messages, Map<Long, List<ChatServiceMessage>> services)
{
    public PrivateChatView
    {
        messages = messages == null ? List.of() : List.copyOf(messages);
        services = services == null ? Map.of() : Map.copyOf(services);
    }
}
