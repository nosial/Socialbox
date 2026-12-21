package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.StandardError;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class OutboxTest
{
    @Test
    public void testClassification()
    {
        assertTrue(Outbox.isPermanent(StandardError.RECIPIENT_NOT_FOUND));
        assertTrue(Outbox.isPermanent(StandardError.RECIPIENT_REJECTED));
        assertFalse(Outbox.isPermanent(StandardError.RATE_LIMITED));
        assertFalse(Outbox.isPermanent(StandardError.SERVER_UNAVAILABLE));
        assertFalse(Outbox.isPermanent(StandardError.CHAT_NOT_READY), "a chat not set up yet is retried");

        assertFalse(Outbox.isPermanentCall(StandardError.BAD_REQUEST));
        assertFalse(Outbox.isPermanentCall(StandardError.FORBIDDEN));
        assertFalse(Outbox.isPermanentCall(StandardError.LIMIT_EXCEEDED));
        assertTrue(Outbox.isPermanentCall(StandardError.RPC_METHOD_NOT_FOUND));
    }

    @Test
    public void testBackoff()
    {
        for(int attempt = 1; attempt < 30; attempt++)
        {
            long wait = Outbox.backoff(attempt, null);
            assertTrue(wait >= 24_000 && wait <= 4_320_000, "attempt " + attempt + " waits " + wait);
        }

        assertTrue(Outbox.backoff(1, 600L) >= 600_000, "never sooner than the peer asked");
        long first = Outbox.backoff(5, null);
        assertTrue(IntStream.range(0, 50).mapToLong(i -> Outbox.backoff(5, null)).anyMatch(wait -> wait != first), "spread by jitter");
    }

    @Test
    public void testBatches()
    {
        List<Integer> sizes = List.of(10, 10, 10, 50, 5, 5, 200, 1);
        List<List<Integer>> batches = Outbox.batches(sizes, size -> size, 3, 60);
        assertEquals(List.of(List.of(10, 10, 10), List.of(50, 5, 5), List.of(200), List.of(1)), batches);
        assertEquals(sizes.size(), batches.stream().mapToInt(List::size).sum());
    }

    @Test
    public void testASlowDomainLeavesRoomForOthers() throws InterruptedException
    {
        Outbox.Worker worker = new Outbox.Worker("test-delivery", () -> {});
        worker.start(16, 60_000);
        CountDownLatch answer = new CountDownLatch(1);
        CountDownLatch served = new CountDownLatch(1);
        try
        {
            for(int i = 0; i < 32; i++)
            {
                worker.serve("slow.example", List.of("slow/" + i), () ->
                {
                    try
                    {
                        answer.await();
                    }
                    catch(InterruptedException e)
                    {
                        Thread.currentThread().interrupt();
                    }
                });
            }

            worker.serve("fast.example", List.of("fast"), served::countDown);
            assertTrue(served.await(10, TimeUnit.SECONDS), "a domain that hangs holds up the others");
        }
        finally
        {
            answer.countDown();
            worker.stop();
        }
    }

    @Test
    public void testSharedReadsNeverOutliveAChange()
    {
        AtomicLong reads = new AtomicLong();
        String space = "#club@coffee.com-" + System.nanoTime();
        long first = SpaceReads.read(space, "0/100", reads::incrementAndGet);
        assertEquals(first, (long) SpaceReads.read(space, "0/100", reads::incrementAndGet), "followers at one position share a read");
        SpaceReads.changed(space);
        assertNotEquals(first, (long) SpaceReads.read(space, "0/100", reads::incrementAndGet), "a change makes the next follower read again");
        assertEquals(2, reads.get());
    }
}
