package net.nosial.socialbox.server.classes.transport;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class DataRequestHandlerTest
{
    @Test
    public void testRanges()
    {
        assertArrayEquals(new long[]{0, 100}, DataRequestHandler.parseRange(null, 100));
        assertArrayEquals(new long[]{10, 90}, DataRequestHandler.parseRange("bytes=10-", 100));
        assertArrayEquals(new long[]{10, 11}, DataRequestHandler.parseRange("bytes=10-20", 100));
        assertArrayEquals(new long[]{90, 10}, DataRequestHandler.parseRange("bytes=90-500", 100));
        assertArrayEquals(new long[]{80, 20}, DataRequestHandler.parseRange("bytes=-20", 100));
    }

    @Test
    public void testUnsatisfiable()
    {
        assertNull(DataRequestHandler.parseRange("bytes=100-", 100));
        assertNull(DataRequestHandler.parseRange("bytes=20-10", 100));
        assertNull(DataRequestHandler.parseRange("bytes=0-1,5-6", 100));
        assertNull(DataRequestHandler.parseRange("items=0-1", 100));
        assertNull(DataRequestHandler.parseRange("bytes=x-1", 100));
    }
}
