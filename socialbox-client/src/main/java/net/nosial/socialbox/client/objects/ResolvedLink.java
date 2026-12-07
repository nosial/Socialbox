package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.objects.addresses.ItemLink;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.chats.ChatMessageView;

/**
 * The item a link names, as its space's origin holds it and verified by the client. One of {@code post} (a board's post
 * or comment) and {@code message} (a group chat's message) is set.
 *
 * @param link The link.
 * @param post The board item, null for a chat link.
 * @param message The chat message, null for a board link.
 */
public record ResolvedLink(ItemLink link, BoardItemView post, ChatMessageView message)
{
    /**
     * Returns when the item was made.
     *
     * @return The time (ms).
     */
    public long time()
    {
        return this.post != null ? this.post.item().time() : this.message.message().time();
    }
}
