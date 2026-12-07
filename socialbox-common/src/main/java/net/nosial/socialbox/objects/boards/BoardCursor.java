package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.objects.addresses.BoardAddress;

/**
 * Where a reader is in one board's change sequence.
 *
 * @param board The board.
 * @param after The last change seen, 0 for everything.
 */
public record BoardCursor(BoardAddress board, long after)
{
}
