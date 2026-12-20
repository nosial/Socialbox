package net.nosial.socialbox.server.integration.support;

import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.chats.ChatMessageView;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public abstract class ChatTestSupport extends SocialboxTestCase
{
    protected OpenedMessage awaitMessage(TestUser user, InboxMessageType type)
    {
        Predicate<MailboxEntry> wanted = candidate -> candidate.summary() != null && candidate.summary().type() == type &&
                !user.address().equals(candidate.summary().from());
        MailboxEntry entry = eventually(() ->
        {
            user.client().inbox().sync();
            return user.client().inbox().listEntries();
        }, entries -> entries.stream().anyMatch(wanted)).stream().filter(wanted).findFirst().orElseThrow();
        return user.client().inbox().open(entry);
    }

    protected static Set<String> messageTexts(List<ChatMessageView> messages)
    {
        return messages.stream().filter(message -> message.content() != null && message.content().text() != null).map(message ->
                message.content().text()).collect(Collectors.toSet());
    }

    /**
     * Returns a chat's messages without its service messages.
     *
     * @param messages The messages.
     * @return What people wrote.
     */
    protected static List<ChatMessageView> written(List<ChatMessageView> messages)
    {
        return messages.stream().filter(message -> !message.isService()).toList();
    }

    /**
     * Returns what a public chat's newest service messages say, as a reader verifies them.
     *
     * @param reader The reader.
     * @param chat The chat.
     * @return The service messages, oldest first.
     */
    protected static List<ChatServiceMessage> services(TestUser reader, ChatAddress chat)
    {
        List<ChatMessageView> history = reader.client().chats().listHistory(chat, null, 50).reversed();
        return reader.client().chats().readServiceMessages(chat, history).values().stream().flatMap(List::stream).toList();
    }
}
