package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.interfaces.SpaceRecordInterface;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.files.FileReference;

import java.util.List;

/**
 * The plaintext of one private board record. It holds exactly one of a log entry, an item with its content, or a vote,
 * each signed by its author's session exactly like on public boards.
 *
 * @param entry A log entry, may be null.
 * @param item An item, may be null.
 * @param content The item's content, may be null.
 * @param vote A vote, may be null.
 * @param standing The author's standing, beside every log entry and now and then beside what it writes, may be null.
 * @param pass The author's scoped pass for the space's thread, beside its standing, so members reach it while it is hidden. May be null.
 * @param keys A secret for the account the entry gives a role or the space to, which only that account opens. May be null.
 */
public record BoardRecord(BoardEntry entry, BoardItem item, BoardContent content, BoardVote vote, Standing standing, ReachPass pass, SealedKey keys) implements SpaceRecordInterface
{
    /**
     * Creates a record without a standing.
     *
     * @param entry A log entry, may be null.
     * @param item An item, may be null.
     * @param content The item's content, may be null.
     * @param vote A vote, may be null.
     */
    public BoardRecord(BoardEntry entry, BoardItem item, BoardContent content, BoardVote vote)
    {
        this(entry, item, content, vote, null, null, null);
    }

    /**
     * Creates a record without a pass.
     *
     * @param entry A log entry, may be null.
     * @param item An item, may be null.
     * @param content The item's content, may be null.
     * @param vote A vote, may be null.
     * @param standing The author's standing, may be null.
     */
    public BoardRecord(BoardEntry entry, BoardItem item, BoardContent content, BoardVote vote, Standing standing)
    {
        this(entry, item, content, vote, standing, null, null);
    }

    @Override
    public List<FileReference> files()
    {
        return this.content == null ? List.of() : this.content.media();
    }
}
