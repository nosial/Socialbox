package net.nosial.socialbox.classes.protocol;

import net.nosial.socialbox.enums.FrameType;
import net.nosial.socialbox.enums.ServerProperty;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class FramesTest
{
    private static final int MAX_PAYLOAD = (int) ServerProperty.MAX_FRAME_SIZE.getMaximum();

    @Test
    public void testRoundTrip()
    {
        for(FrameType type : FrameType.values())
        {
            byte[] frame = Frames.build(type, new byte[]{1, 2, 3});
            assertEquals(type, Frames.type(frame));
            assertArrayEquals(new byte[]{1, 2, 3}, Frames.payload(frame));
        }

        assertArrayEquals(new byte[0], Frames.payload(Frames.build(FrameType.PING, null)));
    }

    @Test
    public void testRefusals()
    {
        assertThrows(IllegalArgumentException.class, () -> Frames.type(null));
        assertThrows(IllegalArgumentException.class, () -> Frames.type(new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> Frames.type(new byte[]{0x00}));
        assertThrows(IllegalArgumentException.class, () -> Frames.type(new byte[]{(byte) 0xff, 1}));
        assertThrows(IllegalArgumentException.class, () -> Frames.type(new byte[MAX_PAYLOAD + 2]));
        assertThrows(IllegalArgumentException.class, () -> Frames.build(FrameType.ENVELOPE, new byte[MAX_PAYLOAD + 1]));
    }
}
