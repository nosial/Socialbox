package net.nosial.socialbox.server.classes.transport;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    public void testAnyHeaderStaysInTheChunk()
    {
        Random random = new Random(0x5B1F022L);
        String alphabet = "bytes=-,0123456789 +x";
        List<String> headers = new ArrayList<>(List.of("", "bytes=", "bytes=-", "bytes=--1", "bytes=-0", "bytes= 5 - 9 ",
                "bytes=99999999999999999999-", "bytes=-99999999999999999999", "bytes=-9223372036854775808", "bytes=9223372036854775807-",
                "bytes=0-9223372036854775807", "bytes=5--1", "bytes=+5-"));
        for(int round = 0; round < 2_000; round++)
        {
            StringBuilder header = new StringBuilder(random.nextBoolean() ? "bytes=" : "");
            for(int length = random.nextInt(24); length > 0; length--)
            {
                header.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }

            headers.add(header.toString());
        }

        for(long size : new long[]{0, 1, 100})
        {
            for(String header : headers)
            {
                long[] range = DataRequestHandler.parseRange(header, size);
                assertTrue(range == null || (range[0] >= 0 && range[1] > 0 && range[0] + range[1] <= size), header + " for " + size + " gave " +
                        Arrays.toString(range));
            }
        }
    }
}
