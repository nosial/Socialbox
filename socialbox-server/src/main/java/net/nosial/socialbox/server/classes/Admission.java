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
}
