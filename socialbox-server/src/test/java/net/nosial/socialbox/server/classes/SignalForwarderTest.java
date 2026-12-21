package net.nosial.socialbox.server.classes;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class SignalForwarderTest
{
    @Test
    public void testOnlySignalsThatFollowCloselyWait()
    {
        assertEquals(0, SignalForwarder.pause(0, 1_000_000, 50), "the first goes out at once");
        assertEquals(30, SignalForwarder.pause(1_000_000, 1_000_020, 50));
        assertEquals(0, SignalForwarder.pause(1_000_000, 1_000_050, 50));
        assertEquals(50, SignalForwarder.pause(2_000_000, 1_000_000, 50), "a clock set back never makes a longer wait");
    }
}
