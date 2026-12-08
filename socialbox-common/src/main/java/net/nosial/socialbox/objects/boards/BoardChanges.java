package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.objects.addresses.BoardAddress;

import java.util.List;

/**
 * What changed on one board after a cursor, as new log entries and the posts and comments that are new or changed
 * (counts included), oldest change first.
 *
 * @param board The board.
 * @param entries The new log entries.
 * @param items The new or changed items.
 * @param cursor The cursor to continue from.
 * @param more Whether more changes follow.
 */
public record BoardChanges(BoardAddress board, List<BoardEntry> entries, List<BoardItemView> items, long cursor, boolean more)
{
    /**
     * Normalizes the lists.
     */
    public BoardChanges
    {
        entries = entries == null ? List.of() : List.copyOf(entries);
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * Returns whether nothing changed.
     *
     * @return True if there are no entries or items.
     */
    public boolean isEmpty()
    {
        return this.entries.isEmpty() && this.items.isEmpty();
    }
}
