package net.nosial.socialbox.server.classes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class WriteBehind
{
    private static final Logger log = LoggerFactory.getLogger(WriteBehind.class);

    private static final int LANES = Math.clamp(Configuration.getDatabaseConfiguration().poolSize() / 4, 2, 32);
    private static final int LANE_CAPACITY = 4096;
    private static final Lane[] LANE = new Lane[LANES];
    private static final AtomicInteger PENDING = new AtomicInteger();
    private static volatile boolean accepting = true;

    static
    {
        for(int i = 0; i < LANES; i++)
        {
            LANE[i] = new Lane(i);
        }
    }

    /**
     * Submits work to run after the response, ordered after earlier work of the same key.
     *
     * @param key The ordering key, such as a session or account identifier.
     * @param work The work.
     */
    public static void submit(Object key, Runnable work)
    {
        if(!accepting)
        {
            run(work);
            return;
        }

        PENDING.incrementAndGet();
        try
        {
            LANE[(key.hashCode() & 0x7fffffff) % LANES].queue.put(work);
        }
        catch(InterruptedException e)
        {
            // Interrupted while the lane was full, but the work still has to happen, so it runs here
            Thread.currentThread().interrupt();
            PENDING.decrementAndGet();
            run(work);
        }
    }

    /**
     * Stops accepting new work (later submissions run inline) and waits until the queued work ran.
     *
     * @param timeoutMillis How long to wait at most.
     * @return True if everything ran, false if the timeout passed first.
     */
    public static boolean flush(long timeoutMillis)
    {
        accepting = false;
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while(PENDING.get() > 0)
        {
            if(System.currentTimeMillis() > deadline)
            {
                log.warn("{} queued writes did not finish before the shutdown deadline", PENDING.get());
                return false;
            }

            try
            {
                Thread.sleep(10);
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return true;
    }

    /**
     * Runs work, logging instead of throwing a failure.
     *
     * @param work The work.
     */
    private static void run(Runnable work)
    {
        try
        {
            work.run();
        }
        catch(RuntimeException e)
        {
            log.warn("Deferred write failed: {}", e.getMessage(), e);
        }
    }

    /**
     * One ordered lane, drained by its own virtual thread.
     */
    private static final class Lane
    {
        private final BlockingQueue<Runnable> queue;

        /**
         * Creates and starts a lane.
         *
         * @param index The lane number.
         */
        private Lane(int index)
        {
            this.queue = new LinkedBlockingQueue<>(LANE_CAPACITY);
            Thread.ofVirtual().name("socialbox-write-behind-" + index).start(this::drain);
        }

        /**
         * Runs queued work forever.
         */
        private void drain()
        {
            while(true)
            {
                Runnable work;
                try
                {
                    work = this.queue.poll(1, TimeUnit.SECONDS);
                }
                catch(InterruptedException e)
                {
                    return;
                }

                if(work != null)
                {
                    run(work);
                    PENDING.decrementAndGet();
                }
            }
        }
    }
}
