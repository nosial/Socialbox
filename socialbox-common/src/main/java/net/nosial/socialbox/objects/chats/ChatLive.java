package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.objects.spaces.SealedRecord;

import java.util.List;

/**
 * A chat's live push (and long-poll) carries the messages of a public group chat, the sealed records of a private group
 * chat, or the envelopes of an account's direct chats, with the cursor they bring the reader to.
 *
 * @param chat The chat's address, or {@code direct} for an account's direct chat relay.
 * @param cursor The position after these changes.
 * @param messages A public chat's messages, service messages among them.
 * @param records A private chat's sealed records.
 * @param envelopes Direct chat envelopes.
 */
public record ChatLive(String chat, long cursor, List<ChatMessageView> messages, List<SealedRecord> records, List<ChatEnvelope> envelopes)
{
    /**
     * Normalizes the lists.
     */
    public ChatLive
    {
        messages = messages == null ? List.of() : List.copyOf(messages);
        records = records == null ? List.of() : List.copyOf(records);
        envelopes = envelopes == null ? List.of() : List.copyOf(envelopes);
    }
}
