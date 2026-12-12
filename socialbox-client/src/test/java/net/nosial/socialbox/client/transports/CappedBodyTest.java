package net.nosial.socialbox.client.transports;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CappedBodyTest
{
    /**
     * A body within the cap is read whole, an empty one too.
     */
    @Test
    public void testReadsWithinTheCap() throws Exception
    {
        CappedBody body = new CappedBody(8, ignored -> {});
        body.onSubscribe(subscription(new AtomicBoolean()));
        body.onNext(List.of(ByteBuffer.wrap(new byte[]{1, 2, 3}), ByteBuffer.wrap(new byte[]{4, 5, 6, 7, 8})));
        body.onComplete();
        assertArrayEquals(new byte[]{1, 2, 3, 4, 5, 6, 7, 8}, body.getBody().toCompletableFuture().get());

        CappedBody empty = new CappedBody(8, ignored -> {});
        empty.onSubscribe(subscription(new AtomicBoolean()));
        empty.onComplete();
        assertArrayEquals(new byte[0], empty.getBody().toCompletableFuture().get());
    }

    /**
     * A body past the cap fails and cancels the response, so no more of it is read.
     */
    @Test
    public void testRefusesPastTheCap()
    {
        AtomicBoolean cancelled = new AtomicBoolean();
        CappedBody body = new CappedBody(4, ignored -> {});
        body.onSubscribe(subscription(cancelled));
        body.onNext(List.of(ByteBuffer.wrap(new byte[3]), ByteBuffer.wrap(new byte[2])));
        assertTrue(cancelled.get());
        assertThrows(ExecutionException.class, () -> body.getBody().toCompletableFuture().get());
    }

    private static Flow.Subscription subscription(AtomicBoolean cancelled)
    {
        return new Flow.Subscription()
        {
            @Override
            public void request(long n)
            {
            }

            @Override
            public void cancel()
            {
                cancelled.set(true);
            }
        };
    }
}
