package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.objects.addresses.ChatAddress;

import java.util.List;

/**
 * What changed in a public group chat after a cursor, as log entries, roster batches and messages new or changed
 * (edited, deleted, reacted to), oldest change first.
 *
 * @param chat The chat.
 * @param entries The log entries.
 * @param messages The messages.
 * @param cursor Where to continue.
 * @param more Whether more is waiting.
 * @param roster The roster batches (joins and leaves), each signed by the origin.
 */
public record ChatChanges(ChatAddress chat, List<ChatEntry> entries, List<ChatMessageView> messages, long cursor, boolean more, List<ChatRosterBatch> roster)
{
    /**
     * Normalizes the lists.
     */
    public ChatChanges
    {
        entries = entries == null ? List.of() : List.copyOf(entries);
        messages = messages == null ? List.of() : List.copyOf(messages);
        roster = roster == null ? List.of() : List.copyOf(roster);
    }

    /**
     * Returns whether nothing changed.
     *
     * @return True if there are no entries, roster batches or messages.
     */
    public boolean isEmpty()
    {
        return this.entries.isEmpty() && this.messages.isEmpty() && this.roster.isEmpty();
    }
}
