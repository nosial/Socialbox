package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AdmissionTest
{
    private static final int SLOTS = 16;

    @BeforeEach
    public void configure(@TempDir Path directory) throws IOException, ReflectiveOperationException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, """
                transport:
                  max_requests: %d
                  admission_wait: 100
                """.formatted(SLOTS));
        Configuration.initialize(file);
        resetPermits();
    }

    @AfterEach
    public void reset() throws ReflectiveOperationException
    {
        Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
        resetPermits();
    }

    private static void resetPermits() throws ReflectiveOperationException
    {
        Field permits = Admission.class.getDeclaredField("permits");
        permits.setAccessible(true);
        permits.set(null, null);
    }

    private static final class Held implements AutoCloseable
    {
        private final CountDownLatch release = new CountDownLatch(1);
        private final List<Thread> threads = new ArrayList<>();

        private Held(int slots) throws InterruptedException
        {
            CountDownLatch admitted = new CountDownLatch(slots);
            for(int i = 0; i < slots; i++)
            {
                this.threads.add(Thread.ofVirtual().start(() -> Admission.admit(() ->
                {
                    admitted.countDown();
                    try
                    {
                        this.release.await();
                    }
                    catch(InterruptedException e)
                    {
                        Thread.currentThread().interrupt();
                    }

                    return null;
                })));
            }

            assertTrue(admitted.await(10, TimeUnit.SECONDS), "The slots were not all admitted");
        }

        @Override
        public void close() throws InterruptedException
        {
            this.release.countDown();
            for(Thread thread : this.threads)
            {
                thread.join(10_000);
            }
        }
    }

    @Test
    public void testSheddingWhenFull() throws InterruptedException
    {
        try(Held ignored = new Held(SLOTS))
        {
            SocialboxException busy = assertThrows(SocialboxException.class, () -> Admission.admit(() -> "never runs"));
            assertEquals(StandardError.SERVER_UNAVAILABLE, busy.getError());
            assertTrue(busy.getRetryAfter() != null && busy.getRetryAfter() > 0);
        }

        assertEquals("ran", Admission.admit(() -> "ran"));
    }

    @Test
    public void testNestedAdmission() throws InterruptedException
    {
        try(Held ignored = new Held(SLOTS - 1))
        {
            assertEquals("inner", Admission.admit(() -> Admission.admit(() -> "inner")));
        }
    }

    @Test
    public void testWaitingGivesTheSlotBack() throws InterruptedException
    {
        Admission.admit(() -> Admission.whileWaiting(() ->
        {
            try(Held ignored = new Held(SLOTS))
            {
                assertThrows(SocialboxException.class, () -> Admission.admit(() -> "refused"));
            }
            catch(InterruptedException e)
            {
                throw new AssertionError(e);
            }

            return null;
        }));

        try(Held ignored = new Held(SLOTS))
        {
            assertThrows(SocialboxException.class, () -> Admission.admit(() -> "refused"));
        }
    }
}
