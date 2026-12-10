package net.nosial.socialbox.classes.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ReplayWindowSeenTest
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
}
