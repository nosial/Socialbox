package net.nosial.socialbox.client.objects.boards;

import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardState;

import java.util.List;

/**
 * A private board as its member's client reconstructs it from the decrypted records. It holds the log replayed with the
 * board's rules, and the posts and comments that the rules allow, with their votes counted. Records that break the
 * rules, or whose signatures do not belong to their authors, are left out.
 *
 * @param state The board's state.
 * @param items The posts and comments, oldest first.
 */
public record PrivateBoardView(BoardState state, List<BoardItemView> items)
{
    /**
     * Returns the posts and comments that carry files, newest first, as {@code boardsListFiles} does for a public board.
     *
     * @return The posts and comments.
     */
    public List<BoardItemView> files()
    {
        return this.items.reversed().stream().filter(view -> view.content() != null && !view.content().media().isEmpty()).toList();
    }
}
