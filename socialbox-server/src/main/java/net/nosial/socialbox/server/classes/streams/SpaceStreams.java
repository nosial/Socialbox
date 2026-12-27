package net.nosial.socialbox.server.classes.streams;

import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;

import java.util.ArrayList;
import java.util.List;

final class SpaceStreams
{
    /**
     * Reads a private space's sealed records after a position.
     *
     * @param space The space.
     * @param after The position.
     * @param limit The most records.
     * @return The page, whose items are sealed records.
     */
    static UpdatePage sealed(SpaceAddressInterface space, long after, int limit)
    {
        CursorPage<SealedRecord> page = PrivateSpaceManager.get(space, after, limit);
        return new UpdatePage(space.toString(), after, new ArrayList<>(page.items()), Math.max(after, page.cursor()), page.more(), false, null, null);
    }

    /**
     * Wraps one changes object of a public space (its log entries and items after a position) as a page.
     *
     * @param stream The space.
     * @param after The position.
     * @param changes The changes, null if none.
     * @param empty Whether the changes hold nothing.
     * @param cursor The position after them.
     * @param more Whether more wait.
     * @return The page, holding the changes object as its one item.
     */
    static UpdatePage changes(String stream, long after, Object changes, boolean empty, long cursor, boolean more)
    {
        return new UpdatePage(stream, after, changes == null || empty ? List.of() : List.of(changes), Math.max(after, cursor), more, false, null, null);
    }
}
