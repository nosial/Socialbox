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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.enums.FunctionSet;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.InboxReceipt;
import net.nosial.socialbox.server.SocialboxServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.ToLongFunction;

public final class Outbox
{
    private static final Logger log = LoggerFactory.getLogger(Outbox.class);

    private static final Cache<ByteBuffer, Boolean> VERIFIED_ROOTS = Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(Duration.ofMinutes(10)).build();
    public static final long LEASE = 30_000L;
    public static final int CLAIM_BATCH = 2000;

    /**
     * Returns whether an item's own refusal is final.
     *
     * @param error The error the peer answered for the item.
     * @return True if retrying cannot change it.
     */
    public static boolean isPermanent(StandardError error)
    {
        return error == null || error.retry() == StandardError.Retry.NEVER;
    }

    /**
     * Returns whether the failure of a whole call is final for every item of the batch, which happens only when the
     * peer does not offer the method at all. Anything else (unreachable, busy, a refusal of this batch or of this
     * server's session) may change, and is retried until the items' lifetime ends.
     *
     * @param error The call's error.
     * @return True if final.
     */
    public static boolean isPermanentCall(StandardError error)
    {
        return error == StandardError.RPC_METHOD_NOT_FOUND || error == StandardError.FEATURE_DISABLED;
    }

    /**
     * Returns how long to wait before the next attempt, which is 30 s doubling up to an hour, spread by a fifth either
     * way so items that failed together do not come back together, and never sooner than the peer asked.
     *
     * @param attempts The attempts made so far, at least 1.
     * @param retryAfter The peer's {@code retry_after} in seconds, may be null.
     * @return The wait in milliseconds.
     */
    public static long backoff(int attempts, Long retryAfter)
    {
        long base = Math.min(3_600_000L, 30_000L << Math.min(20, Math.max(0, attempts - 1)));
        long jittered = (long) (base * (0.8 + 0.4 * ThreadLocalRandom.current().nextDouble()));
        return Math.max(jittered, retryAfter == null ? 0 : Math.min(86_400_000L, retryAfter * 1000L));
    }

    /**
     * Splits items into batches a peer accepts, each with at most {@code maxCount} items and {@code maxBytes} bytes (an
     * item larger than {@code maxBytes} goes alone; the caller refuses items the peer could never take).
     *
     * @param items The items, in order.
     * @param size An item's size.
     * @param maxCount The most items per batch.
     * @param maxBytes The most bytes per batch.
     * @param <T> The item type.
     * @return The batches.
     */
    public static <T> List<List<T>> batches(List<T> items, ToLongFunction<T> size, int maxCount, long maxBytes)
    {
        List<List<T>> batches = new ArrayList<>();
        List<T> batch = new ArrayList<>();
        long bytes = 0;
        for(T item : items)
        {
            long itemSize = size.applyAsLong(item);
            if(!batch.isEmpty() && (batch.size() >= Math.max(1, maxCount) || bytes + itemSize > maxBytes))
            {
                batches.add(batch);
                batch = new ArrayList<>();
                bytes = 0;
            }

            batch.add(item);
            bytes += itemSize;
        }

        if(!batch.isEmpty())
        {
            batches.add(batch);
        }

        return batches;
    }

    @FunctionalInterface
    public interface Failure<T>
    {
        /**
         * Records the failure.
         *
         * @param item The item.
         * @param error The error.
         * @param message Its description.
         * @param permanent Whether retrying cannot help.
         * @param retryAfter The peer's {@code retry_after} in seconds, may be null.
         */
        void fail(T item, StandardError error, String message, boolean permanent, Long retryAfter);
    }

    /**
     * Returns another server's information when it takes part in a function set, or fails every item and returns null.
     * An unreachable server is retried, one without the function set fails for good.
     *
     * @param domain The other server's domain.
     * @param set The function set the items need.
     * @param items The items for it.
     * @param failure Records a failure.
     * @return The information, or null.
     */
    public static <T> ServerInfo peer(String domain, FunctionSet set, List<T> items, Failure<T> failure)
    {
        ServerInfo information;
        try
        {
            information = Federation.getServerInfo(domain);
        }
        catch(SocialboxException e)
        {
            items.forEach(item -> failure.fail(item, e.getError(), e.getMessage(), false, e.getRetryAfter()));
            return null;
        }

        if(!information.supports(set))
        {
            items.forEach(item -> failure.fail(item, StandardError.RECIPIENT_REJECTED, domain + " has no " + set.getName(), true, null));
            return null;
        }

        return information;
    }

    public static final class Worker
    {
        private final String name;
        private final Runnable pass;
        private final Set<String> inFlight;
        private final AtomicBoolean wakePending;
        private final Cache<String, Semaphore> shares;
        private volatile Semaphore domains;
        private volatile int domainShare;
        private volatile ScheduledExecutorService scheduler;

        /**
         * Creates a stopped worker.
         *
         * @param name The worker's thread name.
         * @param pass One pass, which claims and starts deliveries.
         */
        public Worker(String name, Runnable pass)
        {
            this.name = name;
            this.pass = pass;
            this.inFlight = ConcurrentHashMap.newKeySet();
            this.wakePending = new AtomicBoolean();
            this.shares = Caffeine.newBuilder().weakValues().build();
            this.domains = new Semaphore(1);
            this.domainShare = 1;
        }

        /**
         * Starts the worker, unless it runs already.
         *
         * @param maxDomains The most domains served at once.
         * @param intervalMillis How often it looks for due items.
         */
        public synchronized void start(int maxDomains, long intervalMillis)
        {
            if(this.scheduler != null)
            {
                return;
            }

            this.domains = new Semaphore(Math.max(1, maxDomains));
            this.domainShare = Math.max(1, maxDomains / 8);
            this.scheduler = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name(this.name).daemon().factory());
            this.scheduler.scheduleWithFixedDelay(this::runPass, 1000, Math.max(50, intervalMillis), TimeUnit.MILLISECONDS);
        }

        /**
         * Stops the worker.
         */
        public synchronized void stop()
        {
            if(this.scheduler != null)
            {
                this.scheduler.shutdownNow();
                this.scheduler = null;
            }
        }

        /**
         * Runs a pass soon. Wakes while one is already waiting to run collapse into it.
         */
        public void wake()
        {
            ScheduledExecutorService current = this.scheduler;
            if(current != null && this.wakePending.compareAndSet(false, true))
            {
                try
                {
                    current.execute(() ->
                    {
                        this.wakePending.set(false);
                        this.runPass();
                    });
                }
                catch(RejectedExecutionException e)
                {
                    this.wakePending.set(false);
                }
            }
        }

        /**
         * Runs a pass, catching and logging any exception.
         */
        private void runPass()
        {
            try
            {
                this.pass.run();
            }
            catch(RuntimeException e)
            {
                log.error("{} failed to claim deliveries", this.name, e);
            }
        }

        /**
         * Returns whether an item may be claimed, which is when no attempt of it is running.
         *
         * @param key The item's key.
         * @return True if free.
         */
        public boolean isFree(String key)
        {
            return !this.inFlight.contains(key);
        }

        /**
         * Marks claimed items as running.
         *
         * @param keys Their keys.
         */
        public void begin(List<String> keys)
        {
            this.inFlight.addAll(keys);
        }

        /**
         * Marks an item's attempt as finished.
         *
         * @param key Its key.
         */
        public void end(String key)
        {
            this.inFlight.remove(key);
        }

        /**
         * Marks claimed items as running and serves them domain by domain.
         *
         * @param claimed The claimed items.
         * @param key An item's key.
         * @param domain An item's domain.
         * @param deliver Delivers one domain's items.
         */
        public <T> void dispatch(List<T> claimed, Function<T, String> key, Function<T, String> domain, BiConsumer<String, List<T>> deliver)
        {
            this.begin(claimed.stream().map(key).toList());
            Map<String, List<T>> byDomain = new LinkedHashMap<>();
            for(T item : claimed)
            {
                byDomain.computeIfAbsent(domain.apply(item), ignored -> new ArrayList<>()).add(item);
            }

            byDomain.forEach((name, items) -> this.serve(name, items.stream().map(key).toList(), () -> deliver.accept(name, items)));
        }

        /**
         * Serves one domain's items on a virtual thread, at most {@code maxDomains} passes at once, of which one domain
         * takes at most an eighth, so a domain that hangs never holds up the others. The items stay marked running
         * until {@code work} finished with them.
         *
         * @param domain The domain.
         * @param keys The items' keys, released when the work ends.
         * @param work The work.
         */
        public void serve(String domain, List<String> keys, Runnable work)
        {
            SocialboxServer.EXECUTOR.execute(() ->
            {
                Semaphore share = this.shares.get(domain, ignored -> new Semaphore(this.domainShare));
                Semaphore all = this.domains;
                try
                {
                    // The domain's own share comes first, so passes waiting for a slow domain hold no place of the others
                    share.acquire();
                    try
                    {
                        all.acquire();
                        try
                        {
                            work.run();
                        }
                        finally
                        {
                            all.release();
                        }
                    }
                    finally
                    {
                        share.release();
                    }
                }
                catch(InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                }
                catch(RuntimeException e)
                {
                    log.error("{} failed a delivery pass", this.name, e);
                }
                finally
                {
                    keys.forEach(this::end);
                }
            });
        }
    }

    /**
     * Checks that an inbox receipt is for this recipient and delivery, is in the tree of receipts it claims, and that the
     * tree's root is signed by a host key trusted for the recipient's domain. A root is checked once for its batch.
     *
     * @param domain The recipient's domain.
     * @param recipient The recipient.
     * @param deliveryUuid The delivery.
     * @param receipt The receipt, may be null.
     * @return True if valid.
     */
    public static boolean isValidReceipt(String domain, PeerAddress recipient, UUID deliveryUuid,
                                         InboxReceipt receipt)
    {
        return receipt != null && recipient.equals(receipt.recipient()) && Objects.equals(deliveryUuid, receipt.deliveryUuid()) &&
                receipt.isWellFormed() && rootVerified(receipt) && Federation.isTrustedHostKey(domain, receipt.hostKey());
    }

    /**
     * Whether a receipt's root signature checks, remembered for the rest of its batch.
     *
     * @param receipt The receipt.
     * @return True if verified.
     */
    private static boolean rootVerified(InboxReceipt receipt)
    {
        if(receipt.signature() == null)
        {
            return false;
        }

        ByteBuffer key = ByteBuffer.wrap(Cryptography.hash(new LpWriter().lp(receipt.tbs()).lp(receipt.signature()).toByteArray()));
        if(VERIFIED_ROOTS.getIfPresent(key) != null)
        {
            return true;
        }

        boolean verified = receipt.verifySignature();
        if(verified)
        {
            VERIFIED_ROOTS.put(key, true);
        }

        return verified;
    }
}
