package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RetriesTest
{
    private static SocialboxException error(StandardError error)
    {
        return new SocialboxException(error, error.name());
    }

    private static SocialboxException busy(long retryAfter)
    {
        return new SocialboxException(StandardError.SERVER_UNAVAILABLE, "busy", Map.of(SocialboxException.RETRY_AFTER, retryAfter));
    }

    @Test
    public void testFinalFailures()
    {
        for(StandardError error : new StandardError[]{StandardError.RPC_INVALID_ARGUMENTS, StandardError.FORBIDDEN, StandardError.REPLAY_DETECTED,
                StandardError.SESSION_NOT_FOUND, StandardError.SESSION_EXPIRED})
        {
            assertEquals(-1, Retries.delay(error(error), 1), error.name());
        }

        assertEquals(-1, Retries.delay(new SocialboxException(null, "unknown"), 1));
    }

    @Test
    public void testDelays()
    {
        assertTrue(Retries.delay(busy(2), 1) >= 2_000L);
        assertEquals(-1, Retries.delay(busy(Retries.MAX_WAIT / 1000 + 1), 1));

        for(int i = 0; i < 50; i++)
        {
            long first = Retries.delay(error(StandardError.INTERNAL_SERVER_ERROR), 1);
            assertTrue(first >= 125 && first < 375, String.valueOf(first));
            long late = Retries.delay(error(StandardError.INTERNAL_SERVER_ERROR), 40);
            assertTrue(late >= Retries.MAX_WAIT / 2 && late < Retries.MAX_WAIT * 3 / 2, String.valueOf(late));
        }
    }

    @Test
    public void testIdempotent()
    {
        AtomicInteger calls = new AtomicInteger();
        assertEquals("done", Retries.idempotent(() ->
        {
            if(calls.incrementAndGet() < 3)
            {
                throw error(StandardError.INTERNAL_SERVER_ERROR);
            }

            return "done";
        }));
        assertEquals(3, calls.get());

        calls.set(0);
        SocialboxException refused = error(StandardError.RPC_INVALID_ARGUMENTS);
        assertSame(refused, assertThrows(SocialboxException.class, () -> Retries.idempotent(() ->
        {
            calls.incrementAndGet();
            throw refused;
        })));
        assertEquals(1, calls.get());

        calls.set(0);
        assertThrows(IllegalStateException.class, () -> Retries.idempotent(() ->
        {
            calls.incrementAndGet();
            throw new IllegalStateException("bug");
        }));
        assertEquals(1, calls.get());

        calls.set(0);
        assertThrows(SocialboxException.class, () -> Retries.idempotent(() ->
        {
            calls.incrementAndGet();
            throw busy(5);
        }, 1_000L));
        assertEquals(1, calls.get());
    }
}
