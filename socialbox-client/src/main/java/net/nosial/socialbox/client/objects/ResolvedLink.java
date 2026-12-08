package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.boards.BoardInfo;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.chats.ChatInfo;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.files.FileReference;

/**
 * What a hotlink names, as its origin holds it and verified by the client. The field of the
 * hotlink's type is set: {@code peer} for an account, {@code board} or {@code chat} for a space, {@code post} (a board's
 * post or comment) or {@code message} (a group chat's message) for an item, and {@code file} for a file, with the
 * {@code post} or {@code message} that carries it when one does.
 *
 * @param link The hotlink.
 * @param peer The account, null for any other type.
 * @param board The board, null for any other type.
 * @param chat The group chat, null for any other type.
 * @param post The board item, or the one a board's file was found in; null otherwise.
 * @param message The chat message, or the one a chat's file was found in; null otherwise.
 * @param file The file with its key, null for any other type.
 */
public record ResolvedLink(Hotlink link, Peer peer, BoardInfo board, ChatInfo chat, BoardItemView post, ChatMessageView message, FileReference file)
{
    /**
     * Returns when the item was made.
     *
     * @return The time (ms), 0 if the hotlink names no item.
     */
    public long time()
    {
        if(this.post != null)
        {
            return this.post.item().time();
        }

        return this.message != null ? this.message.message().time() : 0;
    }
}
