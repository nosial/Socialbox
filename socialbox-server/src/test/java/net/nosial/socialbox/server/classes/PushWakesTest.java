package net.nosial.socialbox.server.classes;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PushWakesTest
{
    @Test
    public void testOneWakePerInterval()
    {
        assertEquals(0, PushWakes.delay(null, 1_000, 30_000));
        assertEquals(20_000, PushWakes.delay(1_000L, 11_000, 30_000));
        assertEquals(0, PushWakes.delay(1_000L, 31_000, 30_000));
    }

    @Test
    public void testFollowedStreams()
    {
        assertTrue(PushWakes.follows(List.of(), "inbox"));
        assertTrue(PushWakes.follows(List.of(), "direct"));
        assertTrue(PushWakes.follows(List.of(), "alerts"));
        assertTrue(PushWakes.follows(List.of(), "account"));
        assertFalse(PushWakes.follows(List.of(), "sync"));
        assertTrue(PushWakes.follows(List.of("inbox"), "inbox"));
        assertFalse(PushWakes.follows(List.of("inbox"), "direct"));
    }
}
