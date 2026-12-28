/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

public final class Retries
{
    public static final long DEFAULT_BUDGET = 60_000L; // How long resending is kept up at most, in milliseconds.

    public static final long MAX_WAIT = 10_000L; // The longest single wait sat out automatically, in milliseconds; a server asking for longer is answered to the caller.

    private Retries()
    {
    }

    /**
     * Runs an idempotent request, resending it while it fails with a retryable error and the budget lasts.
     *
     * @param request The request (it must send the same identifiers every time).
     * @param <T> The result type.
     * @return The result.
     * @throws SocialboxException The last failure, when it is final or the budget is spent.
     */
    public static <T> T idempotent(Supplier<T> request)
    {
        return idempotent(request, DEFAULT_BUDGET);
    }

    /**
     * Runs an idempotent request, resending it while it fails with a retryable error and the budget lasts.
     *
     * @param request The request.
     * @param budgetMillis How long to keep trying.
     * @param <T> The result type.
     * @return The result.
     */
    public static <T> T idempotent(Supplier<T> request, long budgetMillis)
    {
        long deadline = System.currentTimeMillis() + budgetMillis;
        for(int attempt = 1; ; attempt++)
        {
            try
            {
                return request.get();
            }
            catch(SocialboxException e)
            {
                long wait = delay(e, attempt);
                if(wait < 0 || System.currentTimeMillis() + wait > deadline)
                {
                    throw e;
                }

                try
                {
                    Thread.sleep(wait);
                }
                catch(InterruptedException interrupted)
                {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    /**
     * Returns how long to wait before resending after a failure, or -1 if it is final. The wait is the server's
     * {@code retry_after}, otherwise 250 ms doubling up to {@link #MAX_WAIT}, with jitter.
     *
     * @param e The failure.
     * @param attempt The attempts made.
     * @return The wait in milliseconds, or -1.
     */
    public static long delay(SocialboxException e, int attempt)
    {
        StandardError error = e.getError();
        if(error == null || error.retry() == StandardError.Retry.NEVER)
        {
            return -1;
        }

        if(error == StandardError.REPLAY_DETECTED || error == StandardError.SESSION_NOT_FOUND || error == StandardError.SESSION_EXPIRED)
        {
            return -1;
        }

        Long retryAfter = e.getRetryAfter();
        if(retryAfter != null && retryAfter * 1000L > MAX_WAIT)
        {
            return -1;
        }

        long backoff = Math.min(MAX_WAIT, 250L << Math.min(6, attempt - 1));
        long jittered = (long) (backoff * (0.5 + ThreadLocalRandom.current().nextDouble()));
        return retryAfter == null ? jittered : Math.max(jittered, retryAfter * 1000L);
    }
}
