package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;

import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class Admission
{
    private static final ScopedValue<Boolean> HOLDING = ScopedValue.newInstance();
    private static volatile Semaphore permits;

    /**
     * Returns the shared admission semaphore, initializing it on first access with the configured maximum request count.
     *
     * @return The admission semaphore used to limit concurrent requests.
     */
    private static Semaphore permits()
    {
        Semaphore current = permits;
        if(current == null)
        {
            synchronized(Admission.class)
            {
                if(permits == null)
                {
                    permits = new Semaphore(Configuration.getTransportConfiguration().maxRequests());
                }

                current = permits;
            }
        }

        return current;
    }

    /**
     * Runs work in an admission slot, waiting briefly for one.
     *
     * @param work The work.
     * @param <T> The result type.
     * @return The work's result.
     * @throws SocialboxException {@code SERVER_UNAVAILABLE} with {@code retry_after} if no slot frees in time.
     */
    public static <T> T admit(Supplier<T> work)
    {
        if(HOLDING.orElse(false))
        {
            return work.get();
        }

        Semaphore semaphore = permits();
        try
        {
            if(!semaphore.tryAcquire(Configuration.getTransportConfiguration().admissionWait(), TimeUnit.MILLISECONDS))
            {
                Refusals.busy();
                throw new SocialboxException(StandardError.SERVER_UNAVAILABLE, "The server is busy", Map.of(SocialboxException.RETRY_AFTER, 1L));
            }
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new SocialboxException(StandardError.SERVER_UNAVAILABLE, "The server is shutting down", Map.of(SocialboxException.RETRY_AFTER, 5L));
        }

        try
        {
            return ScopedValue.where(HOLDING, true).call(work::get);
        }
        finally
        {
            semaphore.release();
        }
    }

    /**
     * Gives the current slot back while waiting (a long poll), and takes one again afterwards. Waiting for the slot
     * again is not refused, because the request was admitted and only has to answer.
     *
     * @param wait The wait.
     * @param <T> The result type.
     * @return The wait's result.
     */
    public static <T> T whileWaiting(Supplier<T> wait)
    {
        if(!HOLDING.orElse(false))
        {
            return wait.get();
        }

        Semaphore semaphore = permits();
        semaphore.release();
        try
        {
            return ScopedValue.where(HOLDING, false).call(wait::get);
        }
        finally
        {
            semaphore.acquireUninterruptibly();
        }
    }

}
