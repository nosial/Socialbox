package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.interfaces.SpaceRecordInterface;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.files.FileReference;

import java.util.List;

/**
 * What one sealed record of a private group chat holds: one signed log entry, or one signed message with its content.
 *
 * @param entry A log entry, may be null.
 * @param message A message, may be null.
 * @param content The message's content, may be null.
 * @param standing The author's standing, beside every log entry and now and then beside what it writes, may be null.
 * @param pass The author's scoped pass for the space's thread, beside its standing, so members reach it while it is hidden. May be null.
 * @param keys A secret for the account the entry gives a role or the space to, which only that account opens. May be null.
 */
public record ChatRecord(ChatEntry entry, ChatMessage message, ChatContent content, Standing standing, ReachPass pass, SealedKey keys) implements SpaceRecordInterface
{
    /**
     * Creates a record without a standing.
     *
     * @param entry A log entry, may be null.
     * @param message A message, may be null.
     * @param content The message's content, may be null.
     */
    public ChatRecord(ChatEntry entry, ChatMessage message, ChatContent content)
    {
        this(entry, message, content, null, null, null);
    }

    /**
     * Creates a record without a pass.
     *
     * @param entry A log entry, may be null.
     * @param message A message, may be null.
     * @param content The message's content, may be null.
     * @param standing The author's standing, may be null.
     */
    public ChatRecord(ChatEntry entry, ChatMessage message, ChatContent content, Standing standing)
    {
        this(entry, message, content, standing, null, null);
    }

    @Override
    public List<FileReference> files()
    {
        return this.content == null ? List.of() : this.content.files();
    }
}
