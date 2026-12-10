package net.nosial.socialbox.enums;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class StandardErrorTest
{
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
                assertTrue(Set.of(400, 401, 403, 404, 413, 429, 500, 503).contains(status), error + " maps to " + status);
            }
            else
            {
                assertThrows(IllegalStateException.class, error::getHttpStatus, error.name());
            }
        }
    }
}
