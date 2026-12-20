package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.interfaces.SpaceRecordInterface;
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
 */
public record BoardRecord(BoardEntry entry, BoardItem item, BoardContent content, BoardVote vote) implements SpaceRecordInterface
{
    @Override
    public List<FileReference> files()
    {
        return this.content == null ? List.of() : this.content.media();
    }
}
