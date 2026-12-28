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

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.chats.DirectSignal;
import net.nosial.socialbox.objects.p2p.P2pDelivery;
import net.nosial.socialbox.server.SocialboxServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Function;

public final class SignalForwarder<T>
{
    private static final Logger log = LoggerFactory.getLogger(SignalForwarder.class);
    private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("socialbox-signals").daemon().factory());
    private static final long[] RETRY_DELAYS_MS = {1_000, 3_000, 8_000, 15_000};
    public static final SignalForwarder<DirectSignal> TYPING = new SignalForwarder<>("typing signals", 100, 4096, DirectSignal.MAX_PER_CALL, false,
            signal -> signal.recipient().domain(), (client, batch) -> client.host().chatsDeliverSignal(batch));
    public static final SignalForwarder<P2pDelivery> CALLS = new SignalForwarder<>("call signals", 50, 8192, P2pDelivery.MAX_PER_CALL, true,
            delivery -> delivery.recipient().domain(), (client, batch) -> client.host().p2pDeliverSignals(batch));

    private final String name;
    private final long delayMs;
    private final int maxQueued;
    private final int maxPerCall;
    private final boolean retry;
    private final Function<T, String> domainOf;
    private final BiConsumer<SocialboxClient, List<T>> sender;
    private final Map<String, Pending<T>> pending = new ConcurrentHashMap<>();

    /**
     * One domain's gathered signals.
     */
    private static final class Pending<T>
    {
        private final ConcurrentLinkedQueue<T> queue = new ConcurrentLinkedQueue<>();
        private final AtomicInteger size = new AtomicInteger();
        private final AtomicBoolean scheduled = new AtomicBoolean();
        private volatile long lastSent;
    }

    /**
     * Creates a forwarder of signals to their recipient's domain.
     *
     * @param name The kind of signal, for logging.
     * @param delayMs How long signals are gathered before they go out.
     * @param maxQueued How many signals may be queued for a domain before new ones are dropped.
     * @param maxPerCall How many signals are sent in one call to the domain.
     * @param retry Whether to retry after a failure while the signals still matter.
     * @param domainOf Returns the recipient's domain of a signal.
     * @param sender Sends a batch of signals to a domain.
     */
    private SignalForwarder(String name, long delayMs, int maxQueued, int maxPerCall, boolean retry, Function<T, String> domainOf, BiConsumer<SocialboxClient, List<T>> sender)
    {
        this.name = name;
        this.delayMs = delayMs;
        this.maxQueued = maxQueued;
        this.maxPerCall = maxPerCall;
        this.retry = retry;
        this.domainOf = domainOf;
        this.sender = sender;
    }

    /**
     * Queues a direct chat's typing signal for its recipient's domain.
     *
     * @param signal The signal.
     */
    public static void forward(DirectSignal signal)
    {
        TYPING.add(signal);
    }

    /**
     * Queues a signal for its recipient's domain. A full queue drops it.
     *
     * @param signal The signal.
     * @return True if queued.
     */
    public boolean add(T signal)
    {
        String domain = this.domainOf.apply(signal);
        Pending<T> domainPending = this.pending.computeIfAbsent(domain, ignored -> new Pending<>());
        if(domainPending.size.incrementAndGet() > this.maxQueued)
        {
            domainPending.size.decrementAndGet();
            return false;
        }

        domainPending.queue.add(signal);
        if(domainPending.scheduled.compareAndSet(false, true))
        {
            TIMER.schedule(() -> SocialboxServer.EXECUTOR.execute(() -> this.send(domain, domainPending)),
                    pause(domainPending.lastSent, System.currentTimeMillis(), this.delayMs), TimeUnit.MILLISECONDS);
        }

        return true;
    }

    /**
     * Returns how long signals are gathered before they go out.
     *
     * @param last When signals last went to the domain (ms), 0 if never.
     * @param now The time (ms).
     * @param delay The pause between two sends (ms).
     * @return 0 to send now, otherwise the rest of the pause.
     */
    static long pause(long last, long now, long delay)
    {
        return Math.clamp(last + delay - now, 0L, delay);
    }

    /**
     * Sends what a domain gathered, in calls of at most {@link #maxPerCall}.
     *
     * @param domain The domain.
     * @param domainPending The signals.
     */
    private void send(String domain, Pending<T> domainPending)
    {
        domainPending.lastSent = System.currentTimeMillis();
        domainPending.scheduled.set(false);
        while(true)
        {
            List<T> batch = new ArrayList<>(this.maxPerCall);
            T next;
            while(batch.size() < this.maxPerCall && (next = domainPending.queue.poll()) != null)
            {
                domainPending.size.decrementAndGet();
                batch.add(next);
            }

            if(batch.isEmpty())
            {
                return;
            }

            this.attempt(domain, batch, 0, System.currentTimeMillis());
        }
    }

    /**
     * Sends one batch, and for a kind that retries, schedules it again after a failure while the signals still matter.
     *
     * @param domain The domain.
     * @param batch The signals.
     * @param attempt How many times it has been tried.
     * @param queued When the batch was queued (ms).
     */
    private void attempt(String domain, List<T> batch, int attempt, long queued)
    {
        try
        {
            Federation.withExternal(domain, client ->
            {
                this.sender.accept(client, batch);
                return null;
            });
        }
        catch(RuntimeException e)
        {
            long deadline = queued + ProtocolConstant.P2P_RING_TTL.getValue();
            if(this.retry && attempt < RETRY_DELAYS_MS.length && System.currentTimeMillis() + RETRY_DELAYS_MS[attempt] < deadline)
            {
                TIMER.schedule(() -> SocialboxServer.EXECUTOR.execute(() -> this.attempt(domain, batch, attempt + 1, queued)), RETRY_DELAYS_MS[attempt], TimeUnit.MILLISECONDS);
                return;
            }

            log.debug("{} {} for {} were dropped: {}", batch.size(), this.name, domain, e.getMessage());
        }
    }
}
