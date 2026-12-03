package net.nosial.socialbox.objects.updates;

import net.nosial.socialbox.objects.chats.ChatSignal;

import java.util.List;

/**
 * What changed in one update stream after a position (section 15). Every stream has its own item type: events of the
 * account journal, inbox items, sync records, direct chat envelopes, or a space's changes. Pushed pages carry the
 * position they continue from ({@code after}), so a client that missed one notices the gap and polls that stream.
 *
 * @param stream The stream.
 * @param after The position this page continues from.
 * @param items The changes, oldest first.
 * @param cursor The position after the last item, to poll from next.
 * @param more Whether more changes wait beyond this page.
 * @param reset Whether the position given is no longer covered: the client reloads the stream from scratch and
 *              continues from {@code cursor}.
 * @param floor For the direct chat relay, the last position the server forgot (events below it went to devices only).
 * @param signal A transient signal (typing) that changes no position, null otherwise.
 */
public record UpdatePage(String stream, long after, List<Object> items, long cursor, boolean more, boolean reset, Long floor, ChatSignal signal)
{
    /**
     * Normalizes the items.
     */
    public UpdatePage
    {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * Returns whether the page changes nothing.
     *
     * @return True if empty.
     */
    public boolean isEmpty()
    {
        return this.items.isEmpty() && !this.reset && this.signal == null;
    }
}
