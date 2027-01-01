package net.nosial.socialbox.server.classes;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class SpaceReadsTest
{
    @Test
    public void testRefreshAfterChange()
    {
        String space = "test-" + UUID.randomUUID();
        AtomicInteger loads = new AtomicInteger();
        AtomicInteger refreshes = new AtomicInteger();

        assertEquals("full", read(space, loads, refreshes));
        assertEquals("full", read(space, loads, refreshes));
        assertEquals(1, loads.get());
        assertEquals(0, refreshes.get());

        SpaceReads.changed(space);
        assertEquals("full+", read(space, loads, refreshes));
        SpaceReads.changed(space);
        assertEquals("full++", read(space, loads, refreshes));
        assertEquals(1, loads.get());
        assertEquals(2, refreshes.get());
    }

    @Test
    public void testForgetLoadsInFull()
    {
        String space = "test-" + UUID.randomUUID();
        AtomicInteger loads = new AtomicInteger();
        AtomicInteger refreshes = new AtomicInteger();

        read(space, loads, refreshes);
        SpaceReads.forget(space, "tail");
        assertEquals("full", read(space, loads, refreshes));
        assertEquals(2, loads.get());
        assertEquals(0, refreshes.get());
    }

    @Test
    public void testForgetDuringRefresh()
    {
        String space = "test-" + UUID.randomUUID();
        AtomicInteger loads = new AtomicInteger();

        SpaceReads.update(space, "tail", () -> "full" + loads.incrementAndGet(), older -> older + "+");
        SpaceReads.changed(space);
        String during = SpaceReads.update(space, "tail", () -> "full" + loads.incrementAndGet(), older ->
        {
            SpaceReads.forget(space, "tail");
            return older + "+stale";
        });
        assertEquals("full1+stale", during);

        assertEquals("full2", SpaceReads.update(space, "tail", () -> "full" + loads.incrementAndGet(), older -> older + "+"));
    }

    @Test
    public void testChangesPastThePositionWait()
    {
        assertEquals(List.of(3L, 5L), SpaceReads.upTo(List.of(3L, 5L, 6L, 9L), change -> change, 5));
        assertEquals(List.of(), SpaceReads.upTo(List.of(3L), change -> change, 0));
    }

    private static String read(String space, AtomicInteger loads, AtomicInteger refreshes)
    {
        return SpaceReads.update(space, "tail", () ->
        {
            loads.incrementAndGet();
            return "full";
        }, older ->
        {
            refreshes.incrementAndGet();
            return older + "+";
        });
    }
}
