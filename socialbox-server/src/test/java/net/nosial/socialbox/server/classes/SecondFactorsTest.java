package net.nosial.socialbox.server.classes;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class SecondFactorsTest
{
    private static final int MAX_FAILURES = 10;

    @AfterEach
    public void reset()
    {
        Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
    }

    @Test
    public void testConfiguredLockout(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, "accounts:\n  factor_max_failures: 3\n  factor_lockout: 1m\n  factor_max_lockout: 2m\n");
        Configuration.initialize(file);
        long now = System.currentTimeMillis();
        SecondFactors.Attempts attempts = null;
        for(long lockout : new long[]{60_000, 120_000, 120_000})
        {
            attempts = SecondFactors.next(SecondFactors.next(attempts, now), now);
            assertEquals(2, attempts.failures());
            attempts = SecondFactors.next(attempts, now);
            assertEquals(now + lockout, attempts.lockedUntil());
        }
    }

    private static long lockOut(SecondFactors.Attempts[] attempts, long now)
    {
        for(int i = 0; i < MAX_FAILURES; i++)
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
        for(int i = 0; i < MAX_FAILURES * 2; i++)
        {
            attempts = SecondFactors.next(attempts, now + i * Duration.ofHours(2).toMillis());
        }

        assertEquals(1, attempts.failures());
        assertEquals(0, attempts.lockedUntil());
    }
}
