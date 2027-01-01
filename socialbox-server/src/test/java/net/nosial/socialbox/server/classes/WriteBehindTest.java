package net.nosial.socialbox.server.classes;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class WriteBehindTest
{
    @Test
    public void testOrderPerKey() throws InterruptedException
    {
        int keys = 20;
        int perKey = 500;
        List<List<Integer>> seen = new ArrayList<>();
        for(int k = 0; k < keys; k++)
        {
            seen.add(Collections.synchronizedList(new ArrayList<>()));
        }

        CountDownLatch done = new CountDownLatch(keys * perKey);
        for(int i = 0; i < perKey; i++)
        {
            for(int k = 0; k < keys; k++)
            {
                int key = k;
                int value = i;
                WriteBehind.submit("key-" + key, () ->
                {
                    seen.get(key).add(value);
                    done.countDown();
                });
            }
        }

        assertTrue(done.await(30, TimeUnit.SECONDS));
        for(List<Integer> values : seen)
        {
            for(int i = 0; i < perKey; i++)
            {
                assertEquals(i, values.get(i));
            }
        }
    }

    @Test
    public void testFailureDoesNotStopLane() throws InterruptedException
    {
        CountDownLatch done = new CountDownLatch(1);
        WriteBehind.submit("failing", () ->
        {
            throw new IllegalStateException("expected");
        });
        WriteBehind.submit("failing", () ->
        {
            throw new AssertionError("expected");
        });
        WriteBehind.submit("failing", done::countDown);
        assertTrue(done.await(10, TimeUnit.SECONDS));
    }
}
