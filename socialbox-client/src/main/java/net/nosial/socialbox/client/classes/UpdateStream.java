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

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.interfaces.EventListenerInterface;
import net.nosial.socialbox.client.interfaces.UpdateListenerInterface;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

public final class UpdateStream implements AutoCloseable
{
    private static final Set<String> OWN = Set.of(UpdateStreams.INBOX, UpdateStreams.ALERTS, UpdateStreams.DIRECT, UpdateStreams.P2P);
    public static final int WAIT_TIMEOUT = 25;
    private static final long ERROR_DELAY = 5_000L;
    private static final long WATCHDOG_INTERVAL = 60_000L;

    private final SocialboxClient client;
    private final List<EventListenerInterface> listeners;
    private final UpdateListenerInterface pushListener;
    private final Map<String, Long> cursors;
    private final Semaphore wake = new Semaphore(0);
    private final Set<String> behind = ConcurrentHashMap.newKeySet();
    private volatile boolean running;
    private boolean started;
    private Thread poller;
    private Thread waiter;

    /**
     * Creates a stream follower.
     *
     * @param client The connected client.
     * @param streams The streams and the positions to start after; a null position starts with what is new.
     */
    public UpdateStream(SocialboxClient client, Map<String, Long> streams)
    {
        this.client = client;
        this.listeners = new CopyOnWriteArrayList<>();
        this.pushListener = this::onPushed;
        this.cursors = new LinkedHashMap<>(streams);
    }

    /**
     * Returns the account's own streams a server runs. These are the journal and sync store always, and the mailbox, device alerts and
     * direct chats when it runs the inbox and chats, and its call signals when it runs p2p.
     * All of them before the server was reached, and the follower drops those it turns out not to run.
     *
     * @param client The connected client.
     * @return The stream names.
     */
    public static List<String> ownStreams(SocialboxClient client)
    {
        List<String> streams = new ArrayList<>(List.of(UpdateStreams.ACCOUNT, UpdateStreams.SYNC));
        if(runs(client, FunctionSet.INBOX))
        {
            streams.add(UpdateStreams.INBOX);
            streams.add(UpdateStreams.ALERTS);
        }

        if(runs(client, FunctionSet.CHATS))
        {
            streams.add(UpdateStreams.DIRECT);
        }

        if(runs(client, FunctionSet.P2P))
        {
            streams.add(UpdateStreams.P2P);
        }

        return streams;
    }

    private static boolean runs(SocialboxClient client, FunctionSet functionSet)
    {
        return !client.isServerKnown() || client.getServer().information().supports(functionSet);
    }

    /**
     * Adds a listener.
     *
     * @param listener The listener.
     */
    public void addListener(EventListenerInterface listener)
    {
        this.listeners.add(listener);
    }

    /**
     * Returns the position the stream stands at in a stream.
     *
     * @param stream The stream.
     * @return The position, null while unknown.
     */
    public synchronized Long getCursor(String stream)
    {
        return this.cursors.get(stream);
    }

    /**
     * Adds a stream to follow, for example a group chat or a board the account reads. It is subscribed on the next
     * round.
     *
     * @param stream The stream.
     * @param after The position to start after, null for what is new.
     */
    public synchronized void follow(String stream, Long after)
    {
        boolean added = !this.cursors.containsKey(stream);
        this.cursors.putIfAbsent(stream, after);
        if(added)
        {
            // Subscribed on the next round
            this.subscribed = -1;
            this.additions++;
            this.wake.release();
        }
    }

    /**
     * Stops following a stream added with {@link #follow}.
     *
     * @param stream The stream.
     */
    public synchronized void unfollow(String stream)
    {
        this.cursors.remove(stream);
    }

    /**
     * Starts following.
     */
    public void start()
    {
        synchronized(this)
        {
            if(this.started)
            {
                return;
            }

            this.started = true;
            this.running = true;
        }

        this.client.addUpdateListener(this.pushListener);
        this.poller = Thread.ofVirtual().name("socialbox-updates").start(this::run);
        if(!this.client.getTransportType().isStreaming())
        {
            this.waiter = Thread.ofVirtual().name("socialbox-updates-wait").start(this::await);
        }
    }

    @Override
    public void close()
    {
        this.running = false;
        this.client.removeUpdateListener(this.pushListener);
        if(this.poller != null)
        {
            this.poller.interrupt();
        }

        if(this.waiter != null)
        {
            this.waiter.interrupt();
        }
    }

    private volatile long subscribed = -1;
    private long additions;
    private boolean pruned;

    /**
     * Executes the main loop of the update stream follower. This method is responsible for maintaining the
     * connection with the server, managing subscriptions, handling stream updates, and retrying on errors. The loop
     * continues until the `running` flag is set to false, allowing for graceful shutdown.
     */
    private void run()
    {
        int failures = 0;
        while(this.running)
        {
            try
            {
                if(!this.client.isConnected() && !this.client.reconnect())
                {
                    throw new TransportException(StandardError.SERVER_UNAVAILABLE, "Not connected");
                }

                if(!this.pruned)
                {
                    List<String> run = ownStreams(this.client);
                    synchronized(this)
                    {
                        this.cursors.keySet().removeIf(stream -> OWN.contains(stream) && !run.contains(stream));
                    }

                    this.pruned = true;
                }

                this.learnPositions();
                long generation = this.client.getConnectionGeneration();
                if(this.subscribed != generation)
                {
                    long added;
                    List<UpdateCursor> followed;
                    synchronized(this)
                    {
                        added = this.additions;
                        followed = this.cursorList(null);
                    }

                    for(List<UpdateCursor> part : this.chunks(followed))
                    {
                        this.client.updates().subscribe(part, null);
                    }

                    synchronized(this)
                    {
                        if(this.additions == added)
                        {
                            this.subscribed = generation;
                        }
                    }
                }

                String only = this.behind.size() == 1 ? this.behind.iterator().next() : null;
                this.behind.clear();
                this.catchUp(only);
                failures = 0;
                this.wake.tryAcquire(WATCHDOG_INTERVAL, TimeUnit.MILLISECONDS);
                this.wake.drainPermits();
            }
            catch(InterruptedException e)
            {
                return;
            }
            catch(RuntimeException e)
            {
                if(!this.running)
                {
                    return;
                }

                try
                {
                    // A server that says when to come back is believed (within reason); otherwise wait longer each time
                    failures++;
                    Thread.sleep(Math.max(retryDelay(e), Math.min(60_000L, ERROR_DELAY << Math.min(4, failures - 1))));
                }
                catch(InterruptedException interrupted)
                {
                    return;
                }
            }
        }
    }

    /**
     * Waits for updates from the server in a loop and handles retries on failure.
     * This method operates as part of the main execution loop, maintaining a connection
     * to the server and ensuring updates are consistently received. The execution
     * continues until the `running` flag is set to false, permitting a controlled shutdown.
     */
    private void await()
    {
        int failures = 0;
        while(this.running)
        {
            try
            {
                if(this.subscribed < 0)
                {
                    // Nothing is pushed before the first subscription
                    Thread.sleep(250L);
                    continue;
                }

                this.client.awaitPushes(WAIT_TIMEOUT * 1000L);
                failures = 0;
            }
            catch(InterruptedException e)
            {
                return;
            }
            catch(RuntimeException e)
            {
                if(!this.running)
                {
                    return;
                }

                try
                {
                    failures++;
                    Thread.sleep(Math.max(retryDelay(e), Math.min(60_000L, ERROR_DELAY << Math.min(4, failures - 1))));
                }
                catch(InterruptedException interrupted)
                {
                    return;
                }
            }
        }
    }

    /**
     * Updates the position of unknown cursors in the system by synchronizing with
     * the available update streams from the client. This method checks for null cursors
     * corresponding to certain streams and, if found, attempts to resolve them by polling
     * update pages from the client. The resolved cursors are then updated in a thread-safe manner.
     * <p>
     * The process consists of the following steps:
     * 1. Identifies streams with unknown (null) cursors and collects them into a temporary list.
     * 2. If no unknown cursors are found, the method exits early.
     * 3. If unknown cursors exist, it queries the client for update pages that provide position information.
     * 4. Synchronizes access to update the null cursors for relevant streams with their resolved positions.
     * <p>
     * This method ensures thread-safety during both the identification and update phases
     * by employing synchronization blocks.
     */
    private void learnPositions()
    {
        List<UpdateCursor> unknown = new ArrayList<>();
        synchronized(this)
        {
            this.cursors.forEach((stream, cursor) ->
            {
                if(cursor == null)
                {
                    unknown.add(UpdateCursor.of(stream, null));
                }
            });
        }

        if(unknown.isEmpty())
        {
            return;
        }

        for(UpdatePage page : this.client.updates().poll(unknown, null, null).streams())
        {
            synchronized(this)
            {
                if(this.cursors.containsKey(page.stream()) && this.cursors.get(page.stream()) == null)
                {
                    this.cursors.put(page.stream(), page.cursor());
                }
            }
        }
    }

    /**
     * Handles the event when a new page is pushed to the stream. This method processes
     * the pushed page, applies the relevant updates, and manages cursors and state flags
     * like gaps and reset pages based on the content of the pushed page.
     *
     * @param page The {@code UpdatePage} object containing information about the update.
     *             This includes data such as the signal, cursor, or reset flag to determine
     *             how the update should be processed.
     */
    private void onPushed(UpdatePage page)
    {
        if(!this.running)
        {
            return;
        }

        boolean gap;
        synchronized(this)
        {
            Long cursor = this.cursors.get(page.stream());
            if(cursor == null)
            {
                // Not followed, or the catch-up returns it anyway
                return;
            }

            if(page.signal() != null)
            {
                // The chats record the typist (getTypists) before the stream's listeners hear of it
                this.client.chats().acceptSignal(page);
                this.notifyPage(page);
                return;
            }

            if(page.cursor() <= cursor && !page.reset())
            {
                return;
            }

            gap = page.after() != cursor && !page.reset();
            if(!gap)
            {
                this.apply(page);
            }
        }

        if(gap)
        {
            // The follower's own thread catches the stream up (and retries until it did)
            this.behind.add(page.stream());
            this.wake.release();
        }
    }

    /**
     * Polls streams until nothing more waits.
     *
     * @param only One stream, null for all of them.
     */
    private void catchUp(String only)
    {
        while(this.running)
        {
            boolean more = false;
            for(List<UpdateCursor> part : this.chunks(this.cursorList(only)))
            {
                for(UpdatePage page : this.client.updates().poll(part, null, null).streams())
                {
                    this.apply(page);
                    more |= page.more();
                }
            }

            if(!more)
            {
                return;
            }
        }
    }

    /**
     * Divides a list of update cursors into smaller chunks, where each chunk's size is determined
     * by the maximum number of update streams allowed by the server configuration.
     *
     * @param cursors The list of {@code UpdateCursor} objects to be divided into chunks.
     * @return A list of chunks, where each chunk is a sublist of {@code UpdateCursor} objects.
     */
    private List<List<UpdateCursor>> chunks(List<UpdateCursor> cursors)
    {
        int size = ProtocolConstant.UPDATES_MAX_STREAMS.getInt();
        List<List<UpdateCursor>> parts = new ArrayList<>();
        for(int from = 0; from < cursors.size(); from += size)
        {
            parts.add(cursors.subList(from, Math.min(cursors.size(), from + size)));
        }

        return parts;
    }

    /**
     * Creates a list of UpdateCursor objects from the current cursor map.
     * Filters the cursors based on the provided stream name.
     *
     * @param only the specific stream name to filter the cursors. If null, includes all cursors.
     * @return a list of UpdateCursor objects filtered by the specified stream name.
     */
    private synchronized List<UpdateCursor> cursorList(String only)
    {
        List<UpdateCursor> list = new ArrayList<>();
        this.cursors.forEach((stream, cursor) ->
        {
            if(cursor != null && (only == null || only.equals(stream)))
            {
                list.add(UpdateCursor.of(stream, cursor));
            }
        });
        return list;
    }

    /**
     * Processes an UpdatePage object, applying updates based on the provided stream's cursor and page information.
     * Ensures thread safety by synchronizing the method.
     *
     * @param page The UpdatePage object containing stream data, cursor information, and potential updates that need to
     *             be applied. This method checks the stream's current state and applies relevant updates while handling
     *             resets and cursor mismatches.
     */
    private synchronized void apply(UpdatePage page)
    {
        Long cursor = this.cursors.get(page.stream());
        if(cursor == null)
        {
            return;
        }

        if(page.reset())
        {
            this.cursors.put(page.stream(), page.cursor());
            if(UpdateStreams.SYNC.equals(page.stream()))
            {
                this.client.sync().invalidate();
            }

            for(EventListenerInterface listener : this.listeners)
            {
                try
                {
                    listener.onReset(page.stream());
                }
                catch(RuntimeException ignored)
                {
                    // A failing listener must not stop the stream
                }
            }

            return;
        }

        if(page.cursor() <= cursor)
        {
            return;
        }

        if(page.after() != cursor)
        {
            // It overlaps what was applied (a poll that raced a push) or skips ahead. Apply nothing of it, and read the
            // stream again from where it stands
            this.behind.add(page.stream());
            this.wake.release();
            return;
        }

        this.cursors.put(page.stream(), page.cursor());
        if(page.items().isEmpty())
        {
            return;
        }

        if(UpdateStreams.SYNC.equals(page.stream()))
        {
            this.client.sync().invalidate();
        }

        if(UpdateStreams.ACCOUNT.equals(page.stream()))
        {
            for(Object item : page.items())
            {
                Event event = Codec.convert(item, Event.class);
                if(event.id() <= cursor || event.type() == null || event.type() == EventType.UNKNOWN)
                {
                    // An event of a newer server moves the position past it, and nobody is told
                    continue;
                }

                for(EventListenerInterface listener : this.listeners)
                {
                    try
                    {
                        listener.onEvent(event);
                    }
                    catch(RuntimeException ignored)
                    {
                        // A failing listener must not stop the stream
                    }
                }
            }
        }

        this.notifyPage(page);
    }

    /**
     * Notifies all registered event listeners about an update to a page. Each listener's
     * onUpdate method is invoked with the provided UpdatePage object. If a listener throws
     * a runtime exception, it will be ignored, allowing the notification process to
     * continue for other listeners.
     *
     * @param page the UpdatePage object containing the information to be sent to the listeners
     */
    private void notifyPage(UpdatePage page)
    {
        for(EventListenerInterface listener : this.listeners)
        {
            try
            {
                listener.onUpdate(page);
            }
            catch(RuntimeException ignored)
            {
                // A failing listener must not stop the stream
            }
        }
    }

    /**
     * Calculates the delay to be applied before retrying an operation based on the provided error.
     *
     * @param error the RuntimeException to evaluate, which may contain a retry-after value if it is an instance of SocialboxException
     * @return the calculated delay in milliseconds, clamped within the range of 250ms to 60,000ms, or a default error
     *         delay if no retry-after value is provided
     */
    static long retryDelay(RuntimeException error)
    {
        Long seconds = error instanceof SocialboxException e ? e.getRetryAfter() : null;
        return seconds == null ? ERROR_DELAY : Math.clamp(seconds * 1000L, 250L, 60_000L);
    }
}
