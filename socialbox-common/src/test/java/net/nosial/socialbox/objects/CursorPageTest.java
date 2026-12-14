package net.nosial.socialbox.objects;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CursorPageTest
{
    /**
     * A page ends early once its items' bytes pass the budget, and says more follow from the last item it kept.
     */
    @Test
    public void testEndsEarlyByBytes()
    {
        CursorPage<Long> page = CursorPage.of(List.of(1L, 2L, 3L, 4L), 0, 10, position -> position, item -> 100, 250);
        assertEquals(List.of(1L, 2L), page.items());
        assertEquals(2, page.cursor());
        assertTrue(page.more());
    }

    /**
     * The first item is kept whatever its size, so a page always moves on.
     */
    @Test
    public void testKeepsTheFirstItem()
    {
        CursorPage<Long> page = CursorPage.of(List.of(1L, 2L), 0, 10, position -> position, item -> 1000, 10);
        assertEquals(List.of(1L), page.items());
        assertTrue(page.more());
    }

    /**
     * Within the budget the page is cut by its size as before.
     */
    @Test
    public void testWithinTheBudget()
    {
        CursorPage<Long> full = CursorPage.of(List.of(1L, 2L, 3L), 0, 2, position -> position, item -> 1, 1000);
        assertEquals(List.of(1L, 2L), full.items());
        assertTrue(full.more());

        CursorPage<Long> last = CursorPage.of(List.of(1L, 2L), 0, 5, position -> position, item -> 1, 1000);
        assertEquals(List.of(1L, 2L), last.items());
        assertFalse(last.more());
        assertEquals(0, CursorPage.fitting(List.of(1L), 1, item -> 100, 10, false));
    }
}
