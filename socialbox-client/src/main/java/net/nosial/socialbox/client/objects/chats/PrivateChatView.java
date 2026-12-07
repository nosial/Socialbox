package net.nosial.socialbox.client.objects.chats;

import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;

import java.util.List;

/**
 * A private group chat as its members see it. It holds the state its sealed log replays to, the messages the rules
 * allow, folded (edits, deletions, reactions), oldest first, and the service messages its members' signed log entries
 * make.
 *
 * @param state The state.
 * @param messages The messages.
 * @param services The service messages, oldest first.
 */
public record PrivateChatView(ChatState state, List<ChatMessageView> messages, List<ChatServiceMessage> services)
{
    /**
     * Normalizes the lists.
     */
    public PrivateChatView
    {
        messages = messages == null ? List.of() : List.copyOf(messages);
        services = services == null ? List.of() : List.copyOf(services);
    }
}
