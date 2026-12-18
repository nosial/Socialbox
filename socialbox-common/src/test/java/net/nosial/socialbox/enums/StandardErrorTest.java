package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.CodedEnumInterface;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class StandardErrorTest
{
    private static final Set<Integer> TRANSPORT_STATUSES = Set.of(400, 401, 403, 404, 413, 429, 500, 503);

    @Test
    public void testFamilies()
    {
        Set<Integer> codes = new HashSet<>();
        for(StandardError error : StandardError.values())
        {
            assertTrue(codes.add(error.getCode()), "Duplicate code " + error.getCode());
            boolean inRange = error.getCode() <= -1000 && error.getCode() >= -1999;
            assertEquals(inRange, error.isTransport(), error.name());
            if(error.isTransport())
            {
                int status = error.getHttpStatus();
                assertTrue(TRANSPORT_STATUSES.contains(status), error + " maps to " + status);
            }
            else
            {
                assertThrows(IllegalStateException.class, error::getHttpStatus, error.name());
            }
        }
    }

    @Test
    public void testHttpStatusRoundTrip()
    {
        for(int status : TRANSPORT_STATUSES)
        {
            StandardError error = StandardError.fromHttpStatus(status);
            assertTrue(error.isTransport(), error.name());
            assertEquals(status, error.getHttpStatus());
        }

        for(int status : new int[]{0, -1, 200, 204, 302, 418, 502, 504, 999, Integer.MAX_VALUE, Integer.MIN_VALUE})
        {
            assertSame(StandardError.SERVER_UNAVAILABLE, StandardError.fromHttpStatus(status), String.valueOf(status));
        }

        assertEquals(StandardError.Retry.AFTER, StandardError.SERVER_UNAVAILABLE.retry());
    }

    @Test
    public void testDataPlaneNeverSucceeds()
    {
        for(StandardError error : StandardError.values())
        {
            int status = error.getDataPlaneStatus();
            assertTrue(status >= 400 && status <= 599, error + " maps to " + status);
        }

        assertEquals(StandardError.NOT_FOUND.getDataPlaneStatus(), StandardError.ACCESS_INVALID.getDataPlaneStatus());
    }

    @Test
    public void testCodesRoundTrip()
    {
        for(StandardError error : StandardError.values())
        {
            assertSame(error, CodedEnumInterface.fromCode(StandardError.class, error.getCode()));
        }

        assertSame(StandardError.UNKNOWN, CodedEnumInterface.fromCode(StandardError.class, -987_654));
        assertSame(StandardError.UNKNOWN, CodedEnumInterface.fromCode(StandardError.class, Integer.MIN_VALUE));
    }
}
