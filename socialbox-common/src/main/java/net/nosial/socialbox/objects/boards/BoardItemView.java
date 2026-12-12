package net.nosial.socialbox.objects.boards;

/**
 * A post or comment as the origin server serves it: the signed item and its content (as last edited, with the
 * signed edit), and what the server counts. Removed and deleted items keep their place in threads without content.
 *
 * @param item The signed item.
 * @param content The content, null if removed or deleted.
 * @param edit The signed edit the content comes from, null if never edited.
 * @param score Up votes minus down votes.
 * @param upvotes The up votes.
 * @param downvotes The down votes.
 * @param comments The comments under a post (all depths).
 * @param depth The depth of a comment (1 for answers to the post), 0 for posts.
 * @param pinned Whether pinned.
 * @param locked Whether locked.
 * @param removed Whether removed by moderation.
 * @param deleted Whether deleted by its author.
 * @param modseq The position of its latest change in the board's change sequence.
 * @param withheld Whether the server withheld it (management function set), which removed its content.
 */
public record BoardItemView(BoardItem item, BoardContent content, BoardItem edit, long score, long upvotes, long downvotes, long comments, int depth,
                            boolean pinned, boolean locked, boolean removed, boolean deleted, long modseq,
                            boolean withheld)
{
}
