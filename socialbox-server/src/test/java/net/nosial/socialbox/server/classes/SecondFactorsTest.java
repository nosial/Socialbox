package net.nosial.socialbox.server.classes;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class SecondFactorsTest
{
    private static long lockOut(SecondFactors.Attempts[] attempts, long now)
    {
        for(int i = 0; i < SecondFactors.MAX_FAILURES; i++)
        {
            attempts[0] = SecondFactors.next(attempts[0], now);
        }

        return attempts[0].lockedUntil() - now;
    }

    @Test
    public void testLockoutDoubles()
    {
        SecondFactors.Attempts[] attempts = {null};
        long now = System.currentTimeMillis();
        assertEquals(Duration.ofMinutes(15).toMillis(), lockOut(attempts, now));
        assertEquals(Duration.ofMinutes(30).toMillis(), lockOut(attempts, now));
        assertEquals(Duration.ofHours(1).toMillis(), lockOut(attempts, now));
        for(int i = 0; i < 20; i++)
        {
            lockOut(attempts, now);
        }

        assertEquals(Duration.ofDays(1).toMillis(), lockOut(attempts, now));
    }

    @Test
    public void testOldFailuresAreForgotten()
    {
        SecondFactors.Attempts attempts = null;
        long now = System.currentTimeMillis();
        for(int i = 0; i < SecondFactors.MAX_FAILURES * 2; i++)
        {
            attempts = SecondFactors.next(attempts, now + i * Duration.ofHours(2).toMillis());
        }

        assertEquals(1, attempts.failures());
        assertEquals(0, attempts.lockedUntil());
    }
}
