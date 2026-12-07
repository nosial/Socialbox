package net.nosial.socialbox.client.objects.boards;

import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;

/**
 * One post of the combined timeline of the boards a user follows.
 *
 * @param board The board.
 * @param view The post.
 * @param verified Whether its signature checked out against its author's account log.
 */
public record TimelineItem(BoardAddress board, BoardItemView view, boolean verified)
{
}
