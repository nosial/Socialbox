package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.objects.addresses.ChatAddress;

import java.util.List;

/**
 * What changed in a public group chat after a cursor, as log entries and messages (service messages among them) new or changed
 * (edited, deleted, reacted to), oldest change first.
 *
 * @param chat The chat.
 * @param entries The log entries.
 * @param messages The messages.
 * @param cursor Where to continue.
 * @param more Whether more is waiting.
 */
public record ChatChanges(ChatAddress chat, List<ChatEntry> entries, List<ChatMessageView> messages, long cursor, boolean more)
{
    /**
     * Normalizes the lists.
     */
    public ChatChanges
    {
        entries = entries == null ? List.of() : List.copyOf(entries);
        messages = messages == null ? List.of() : List.copyOf(messages);
    }

    /**
     * Returns whether nothing changed.
     *
     * @return True if there are no entries or messages.
     */
    public boolean isEmpty()
    {
        return this.entries.isEmpty() && this.messages.isEmpty();
    }
}
