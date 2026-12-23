package net.nosial.socialbox.objects.chats;

/**
 * What a service message of a group chat comes from. It is the signed log entry, or the signed batch of joins and leaves,
 * that the origin gave a place among the messages. The origin adds nothing of its own, so readers check the signatures
 * and read what happened from them ({@link ChatServiceMessage}).
 *
 * @param entry The log entry, null for a roster batch.
 * @param roster The roster batch, null for a log entry.
 */
public record ChatService(ChatEntry entry, ChatRosterBatch roster)
{
    /**
     * Returns whether this names exactly one source.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return (this.entry == null) != (this.roster == null);
    }
}
