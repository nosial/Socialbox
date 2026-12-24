package net.nosial.socialbox.classes.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ReplayWindowTest
{
    @Test
    public void testSeenVersusStale()
    {
        ReplayWindow window = new ReplayWindow(100, 16);
        assertTrue(window.accept(105));
        assertTrue(window.accept(103));
        assertFalse(window.accept(105));
        assertTrue(window.wasSeen(105), "a duplicate ran");
        assertTrue(window.wasSeen(103));
        assertFalse(window.wasSeen(104), "inside the window but never received");
        assertFalse(window.accept(100));
        assertFalse(window.wasSeen(100), "the restored floor: never ran");
        assertTrue(window.accept(200));
        assertFalse(window.accept(150));
        assertFalse(window.wasSeen(150), "older than the window");
        assertFalse(window.wasSeen(105), "slid out of the window");
    }

    @Test
    public void testOutOfRangeSequenceNumbers()
    {
        ReplayWindow window = new ReplayWindow(-5, 16);
        assertFalse(window.accept(0), "the floor of a new session");
        assertFalse(window.accept(-1));
        assertFalse(window.accept(Long.MIN_VALUE));
        assertTrue(window.accept(1));
        assertEquals(1, window.getHighest());
    }

    @Test
    public void testWindowEdges()
    {
        ReplayWindow window = new ReplayWindow(0, 16);
        assertTrue(window.accept(100));
        assertTrue(window.accept(85), "the oldest slot still inside the window");
        assertFalse(window.accept(84), "one past the window");
        assertTrue(window.accept(116), "a jump of exactly the window clears it");
        assertFalse(window.wasSeen(100));
        assertTrue(window.accept(101), "never received in the new window");
        assertFalse(window.accept(101));
    }

    @Test
    public void testHighestSequenceNumber()
    {
        ReplayWindow window = new ReplayWindow(Long.MAX_VALUE - 3, 16);
        assertTrue(window.accept(Long.MAX_VALUE - 1));
        assertTrue(window.accept(Long.MAX_VALUE));
        assertTrue(window.accept(Long.MAX_VALUE - 2));
        assertFalse(window.accept(Long.MAX_VALUE));
        assertTrue(window.wasSeen(Long.MAX_VALUE));
        assertEquals(Long.MAX_VALUE, window.getHighest());
    }

    @Test
    public void testAStoredWindowGoesOn()
    {
        ReplayWindow window = new ReplayWindow(0, 16);
        assertTrue(window.accept(3));
        assertTrue(window.accept(20));
        ReplayWindow restored = new ReplayWindow(window.getHighest(), window.seen(), 16);
        assertFalse(restored.accept(20));
        assertFalse(restored.accept(4), "older than the window");
        assertTrue(restored.accept(19));
        assertTrue(restored.accept(21));
        assertFalse(restored.accept(19));
    }
}
