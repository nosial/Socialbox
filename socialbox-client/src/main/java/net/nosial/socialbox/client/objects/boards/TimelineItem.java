package net.nosial.socialbox.client.objects.boards;

import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;

/**
 * One post of the combined timeline of the boards a user follows.
 *
 * @param board The board.
 * @param view The post, labelled with what is known of its author.
 * @param verified Whether its author is shown to have written it, which {@link BoardItemView#author()} tells apart further.
 */
public record TimelineItem(BoardAddress board, BoardItemView view, boolean verified)
{
}
