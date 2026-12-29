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

import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.chats.ChatSignal;
import net.nosial.socialbox.objects.updates.UpdateBatch;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.objects.updates.UpdateSelection;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.SessionRpc;
import net.nosial.socialbox.server.interfaces.UpdateStreamProviderInterface;
import net.nosial.socialbox.server.objects.SessionRow;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public final class UpdateHub
{
    private static final Logger log = LoggerFactory.getLogger(UpdateHub.class);

    private static final List<UpdateStreamProviderInterface> PROVIDERS = new CopyOnWriteArrayList<>();
    private static final Map<String, Set<Subscriber>> TOPICS = new ConcurrentHashMap<>();
    private static final Map<UUID, Subscriber> BY_SESSION = new ConcurrentHashMap<>();
    private static final Set<UUID> OPTED_OUT = ConcurrentHashMap.newKeySet();
    private static final int MAX_PENDING_SIGNALS = 16;
    private static final int SIGNALS_PER_SENDER = 2;
    private static final Set<String> ANNOUNCING = ConcurrentHashMap.newKeySet();
    private static final Cache<String, long[]> SIGNAL_BUDGETS = Caffeine.newBuilder().maximumSize(200_000).expireAfterAccess(Duration.ofSeconds(10)).build();
    private static final ScheduledExecutorService RETRIES = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("socialbox-push-retry").daemon().factory());

    /**
     * Registers the provider of a type of stream.
     *
     * @param provider The provider.
     */
    public static void register(UpdateStreamProviderInterface provider)
    {
        PROVIDERS.add(provider);
    }

    /**
     * Returns the provider of a stream.
     *
     * @param stream The stream.
     * @return The provider.
     * @throws SocialboxException NOT_FOUND if no function set of this server provides the stream.
     */
    public static UpdateStreamProviderInterface provider(String stream)
    {
        if(stream != null)
        {
            for(UpdateStreamProviderInterface provider : PROVIDERS)
            {
                if(provider.accepts(stream))
                {
                    return provider;
                }
            }
        }

        throw new SocialboxException(StandardError.NOT_FOUND, "This server provides no such update stream");
    }

    /**
     * Returns the topic of one of an account's own streams.
     *
     * @param stream The stream, e.g. {@code inbox}.
     * @param accountUuid The account.
     * @return The topic.
     */
    public static String topic(String stream, UUID accountUuid)
    {
        return stream + ":" + accountUuid;
    }

    /**
     * Tells the hub that one of an account's own streams changed.
     *
     * @param accountUuid The account.
     * @param stream The stream.
     */
    public static void changed(UUID accountUuid, String stream)
    {
        changed(accountUuid, stream, UpdateStreams.ALERTS.equals(stream));
    }

    /**
     * Tells the hub that one of an account's own streams changed.
     *
     * @param accountUuid The account.
     * @param stream The stream.
     * @param urgent Whether someone waits for the user (a direct message, an alert), so sleeping devices are woken at
     *               high urgency.
     */
    public static void changed(UUID accountUuid, String stream, boolean urgent)
    {
        if(accountUuid != null)
        {
            changed(topic(stream, accountUuid));
            PushWakes.changed(accountUuid, stream, urgent);
        }
    }

    /**
     * Returns whether a session has an update listener. It outlives the connection, so a session may have one and
     * still need a wake ({@link SessionRpc#isReachable}).
     * @param session The session.
     * @return True if it listens.
     */
    public static boolean isListening(UUID session)
    {
        return BY_SESSION.containsKey(session);
    }

    /**
     * Tells the hub that a topic changed, once the current database transaction committed (at once outside one). The
     * managers that write a space's change call this where they assign its position, so every change of every space is
     * announced, from one place, and only after readers can see it.
     *
     * @param topic The topic.
     */
    public static void changedAfterCommit(String topic)
    {
        DatabaseConnection.afterCommit(new Announcement(topic));
    }

    /**
     * An announcement of a topic; equal announcements of one transaction collapse into one.
     */
    private record Announcement(String topic) implements Runnable
    {
        @Override
        public void run()
        {
            SpaceReads.changed(this.topic);
            announce(this.topic);
        }
    }

    /**
     * Runs {@link #changed(String)} on a thread of its own, so the request that committed a change answers without
     * walking every subscriber of the topic (a large chat has a great many). Announcements of a topic that is already
     * waiting to be announced collapse into that one.
     *
     * @param topic The topic.
     */
    private static void announce(String topic)
    {
        if(ANNOUNCING.add(topic))
        {
            Thread.ofVirtual().name("socialbox-announce").start(() ->
            {
                // Removed before the walk, so a change committed during the walk announces the topic once more
                ANNOUNCING.remove(topic);
                changed(topic);
            });
        }
    }

    /**
     * Tells the hub that the streams of a topic changed. Call it after the change is committed.
     *
     * @param topic The topic.
     */
    public static void changed(String topic)
    {
        Set<Subscriber> subscribers = TOPICS.get(topic);
        if(subscribers == null)
        {
            return;
        }

        for(Subscriber subscriber : subscribers)
        {
            Set<String> streams = subscriber.byTopic.get(topic);
            if(streams != null)
            {
                streams.forEach(subscriber::mark);
            }

            schedule(subscriber);
        }
    }

    /**
     * Pushes a transient signal (typing) to the subscribers of a topic; nothing is stored or polled.
     *
     * @param topic The topic.
     * @param signal The signal.
     * @param from The session that sent it, which does not hear it back; null for none.
     */
    public static void signal(String topic, ChatSignal signal, SessionRow from)
    {
        if((signal.from() != null && !signalAllowed(topic + "/" + signal.from(), SIGNALS_PER_SENDER)) ||
                !signalAllowed(topic, Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_TYPING_FANOUT)))
        {
            return;
        }

        push(topic, signal, from);
    }

    /**
     * Pushes a signal the origin paces itself (a call that changed, Calls.announce) to the subscribers of a topic,
     * outside the typing budget, so members typing cannot crowd it out.
     *
     * @param topic The topic.
     * @param signal The signal.
     */
    public static void announce(String topic, ChatSignal signal)
    {
        push(topic, signal, null);
    }

    /**
     * Queues a chat signal for subscribers of the specified topic and schedules each subscriber
     * for delivery. If a source session is provided, that session is excluded from receiving the
     * signal. Subscribers with a full pending signal queue are skipped for additional queued
     * signals, but are still scheduled for processing.
     *
     * @param topic the topic whose subscribers should receive the signal
     * @param signal the chat signal to enqueue for subscribed streams
     * @param from the source session to exclude from delivery, or {@code null} if no session should be excluded
     */
    private static void push(String topic, ChatSignal signal, SessionRow from)
    {
        Set<Subscriber> subscribers = TOPICS.get(topic);
        if(subscribers == null)
        {
            return;
        }

        for(Subscriber subscriber : subscribers)
        {
            if(from != null && subscriber.session.getUuid().equals(from.getUuid()))
            {
                continue;
            }

            Set<String> streams = subscriber.byTopic.get(topic);
            for(String stream : streams == null ? Set.<String>of() : streams)
            {
                if(subscriber.signals.size() < MAX_PENDING_SIGNALS)
                {
                    subscriber.signals.add(new PendingSignal(stream, signal));
                }
            }

            schedule(subscriber);
        }
    }

    /**
     * A signal waiting for a subscriber's flush.
     *
     * @param stream The stream it goes out on.
     * @param signal The signal.
     */
    private record PendingSignal(String stream, ChatSignal signal)
    {
    }

    /**
     * Counts a signal against a budget a second, a topic's ({@code chats_typing_fanout}) or one sender's in a topic.
     */
    private static boolean signalAllowed(String topic, long limit)
    {
        long second = System.currentTimeMillis() / 1000;
        long[] window = SIGNAL_BUDGETS.get(topic, ignored -> new long[2]);
        synchronized(window)
        {
            if(window[0] != second)
            {
                window[0] = second;
                window[1] = 0;
            }

            return ++window[1] <= limit;
        }
    }

    /**
     * Reads the streams a session asks for, at once.
     *
     * @param session The session.
     * @param cursors The streams and positions.
     * @param types The account event types wanted, empty for all.
     * @param limit The most items per stream.
     * @param method The method that asks.
     * @return The pages, in the order asked, without the profiles the session may not see.
     */
    public static UpdateBatch poll(SessionRow session, List<UpdateCursor> cursors, Set<String> types, int limit, String method)
    {
        return new UpdateBatch(read(session, open(session, cursors, method), types, limit, true));
    }

    /**
     * Returns the cursors of the streams a session follows by default, which are its selection or its own streams.
     *
     * @param session The session.
     * @return The cursors, without positions.
     */
    public static List<UpdateCursor> selected(SessionRow session)
    {
        UpdateSelection selection = session.getUpdates();
        List<UpdateCursor> cursors = new ArrayList<>();
        if(selection != null && !selection.streams().isEmpty())
        {
            selection.streams().forEach(stream -> cursors.add(UpdateCursor.of(stream, null)));
            return cursors;
        }

        if(session.getAccountUuid() != null)
        {
            for(String stream : UpdateStreams.OWN)
            {
                if(PROVIDERS.stream().anyMatch(provider -> provider.accepts(stream)))
                {
                    cursors.add(UpdateCursor.of(stream, null));
                }
            }
        }

        return cursors;
    }

    /**
     * Returns the account event types a session hears.
     *
     * @param session The session.
     * @param asked The types asked for in a call, null to use the session's selection.
     * @return The types, empty for all.
     */
    public static Set<String> types(SessionRow session, List<String> asked)
    {
        if(asked != null)
        {
            return Set.copyOf(asked);
        }

        UpdateSelection selection = session.getUpdates();
        return selection == null ? Set.of() : Set.copyOf(selection.types());
    }

    /**
     * Subscribes a session to streams, so their changes are pushed to its update listener. A position replays what
     * came after it; without one the stream is followed from its current position.
     *
     * @param session The session.
     * @param target The session's RPC side, holding its listener.
     * @param cursors The streams.
     * @param types The account event types wanted, empty for all.
     * @param method The method that asks.
     * @return The position each stream is followed from.
     */
    public static UpdateBatch subscribe(SessionRow session, SessionRpc target, List<UpdateCursor> cursors, Set<String> types, String method)
    {
        if(!target.isListening())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Subscribing needs an update listener");
        }

        List<Opened> opened = open(session, cursors, method);
        if(cursors != null && opened.size() < cursors.size())
        {
            Set<String> names = opened.stream().map(stream -> stream.cursor().stream()).collect(Collectors.toSet());
            unsubscribe(session, cursors.stream().map(UpdateCursor::stream).filter(name -> !names.contains(name)).toList());
        }

        Subscriber subscriber = BY_SESSION.computeIfAbsent(session.getUuid(), ignored -> new Subscriber(session, target));
        int max = Configuration.getLimitsConfiguration().getInt(ServerLimit.UPDATES_MAX_SUBSCRIPTIONS);
        long added = opened.stream().filter(stream -> !subscriber.streams.containsKey(stream.cursor().stream())).count();
        if(subscriber.streams.size() + added > max)
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The session follows as many streams as this server allows");
        }

        OPTED_OUT.remove(session.getUuid());

        subscriber.types = types;
        Map<String, Long> heads = heads(session, opened.stream().filter(stream -> stream.cursor().after() == null && !isFollowing(subscriber, stream)).toList());
        List<UpdatePage> positions = new ArrayList<>(opened.size());
        for(Opened stream : opened)
        {
            String name = stream.cursor().stream();
            Long after = stream.cursor().after();
            Followed existing = subscriber.streams.get(name);
            if(after == null && existing != null && existing.topic.equals(stream.topic()))
            {
                positions.add(new UpdatePage(name, existing.cursor, List.of(), existing.cursor, false, false, null, null));
                continue;
            }

            long cursor = after == null ? heads.getOrDefault(name, 0L) : after;
            Followed previous = subscriber.follow(new Followed(name, stream.topic(), stream.provider(), cursor));
            if(previous != null && !previous.topic.equals(stream.topic()) && !subscriber.byTopic.containsKey(previous.topic))
            {
                removeFromTopic(previous.topic, subscriber);
            }

            TOPICS.compute(stream.topic(), (ignored, subscribers) ->
            {
                Set<Subscriber> kept = subscribers == null ? ConcurrentHashMap.newKeySet() : subscribers;
                kept.add(subscriber);
                return kept;
            });

            if(after != null)
            {
                subscriber.mark(name);
            }

            positions.add(new UpdatePage(name, cursor, List.of(), cursor, false, false, null, null));
            if(stream.cursor().proof() != null || UpdateStreams.isProfile(name))
            {
                // Access that ended before the subscription stood was not ended with the others
                try
                {
                    stream.provider().open(session, stream.cursor(), method);
                }
                catch(RuntimeException e)
                {
                    unsubscribe(session, List.of(name));
                    if(UpdateStreams.isProfile(name) && e instanceof SocialboxException refused && refused.is(StandardError.PEER_NOT_FOUND))
                    {
                        positions.removeLast();
                        continue;
                    }

                    throw e;
                }
            }
        }

        if(!target.isListening())
        {
            removeTarget(target);
            return new UpdateBatch(positions);
        }

        schedule(subscriber);
        return new UpdateBatch(positions);
    }

    /**
     * Subscribes a session with an update listener to its streams, unless it opted out. These are its selected streams (by default its own), and, unless it selected streams, the spaces of this
     * server its account follows by membership (the public group chats it is on the roster of). Pushes of those spaces
     * therefore never depend on a client remembering to subscribe again after it reconnected.
     *
     * @param session The session.
     * @param target The session's RPC side.
     */
    public static void autoSubscribe(SessionRow session, SessionRpc target)
    {
        if(session.getAddress() == null || session.isHost() || BY_SESSION.containsKey(session.getUuid()) || OPTED_OUT.contains(session.getUuid()))
        {
            return;
        }

        List<UpdateCursor> cursors = new ArrayList<>(selected(session));
        UpdateSelection selection = session.getUpdates();
        if(selection == null || selection.streams().isEmpty())
        {
            int room = Configuration.getLimitsConfiguration().getInt(ServerLimit.UPDATES_MAX_SUBSCRIPTIONS) - cursors.size();
            for(UpdateStreamProviderInterface provider : PROVIDERS)
            {
                if(room <= 0)
                {
                    break;
                }

                try
                {
                    for(String stream : provider.joined(session, room))
                    {
                        cursors.add(UpdateCursor.of(stream, null));
                        room--;
                    }
                }
                catch(RuntimeException e)
                {
                    log.debug("Could not list the spaces a session follows", e);
                }
            }
        }

        int chunk = ProtocolConstant.UPDATES_MAX_STREAMS.getInt();
        Set<String> types = types(session, null);
        for(int from = 0; from == 0 || from < cursors.size(); from += chunk)
        {
            try
            {
                subscribe(session, target, cursors.subList(from, Math.min(cursors.size(), from + chunk)), types, "updatesSubscribe");
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                log.debug("Could not subscribe a session to its streams", e);
            }
        }
    }

    /**
     * Stops pushing streams to a session.
     *
     * @param session The session.
     * @param streams The streams to stop, null for all (the session then stays unsubscribed until it subscribes).
     * @return True if something was followed.
     */
    public static boolean unsubscribe(SessionRow session, List<String> streams)
    {
        Subscriber subscriber = BY_SESSION.get(session.getUuid());
        if(streams == null)
        {
            OPTED_OUT.add(session.getUuid());
            if(subscriber == null)
            {
                return false;
            }

            remove(subscriber);
            return true;
        }

        boolean removed = false;
        if(subscriber != null)
        {
            for(String stream : streams)
            {
                Followed followed = subscriber.unfollow(stream);
                if(followed != null)
                {
                    removed = true;
                    if(!subscriber.byTopic.containsKey(followed.topic))
                    {
                        removeFromTopic(followed.topic, subscriber);
                    }
                }
            }
        }

        return removed;
    }

    /**
     * Ends every subscription of a topic, after the access they were opened with stopped counting (a private space was
     * rekeyed). Each subscriber is told once that its stream ended. Whoever still has access subscribes again from its position and
     * misses nothing.
     *
     * @param topic The topic.
     */
    public static void end(String topic)
    {
        Set<Subscriber> subscribers = TOPICS.remove(topic);
        if(subscribers == null)
        {
            return;
        }

        for(Subscriber subscriber : subscribers)
        {
            for(String stream : List.copyOf(subscriber.byTopic.getOrDefault(topic, Set.of())))
            {
                if(subscriber.unfollow(stream) != null)
                {
                    subscriber.signals.add(new PendingSignal(stream, new ChatSignal(stream, null, ChatSignal.ENDED, null)));
                }
            }

            schedule(subscriber);
        }
    }

    /**
     * Stops pushing to a session whose listener went away (its RPC was reset, or the listener failed).
     *
     * @param target The session's RPC side.
     */
    public static void removeTarget(SessionRpc target)
    {
        Subscriber subscriber = BY_SESSION.get(target.getSession().getUuid());
        if(subscriber != null)
        {
            remove(subscriber);
        }
    }

    /**
     * Stops pushing to a session (it was closed, revoked or expired).
     *
     * @param session The session.
     */
    public static void removeSession(SessionRow session)
    {
        OPTED_OUT.remove(session.getUuid());
        Subscriber subscriber = BY_SESSION.get(session.getUuid());
        if(subscriber != null)
        {
            remove(subscriber);
        }
    }

    private record Opened(UpdateCursor cursor, UpdateStreamProviderInterface provider, String topic)
    {
    }

    private static final class Followed
    {
        private final String stream;
        private final String topic;
        private final UpdateStreamProviderInterface provider;
        private volatile long cursor;

        private Followed(String stream, String topic, UpdateStreamProviderInterface provider, long cursor)
        {
            this.stream = stream;
            this.topic = topic;
            this.provider = provider;
            this.cursor = cursor;
        }
    }

    private static final class Subscriber
    {
        private final SessionRow session;
        private final SessionRpc target;
        private final Map<String, Followed> streams = new ConcurrentHashMap<>();
        private final Map<String, Set<String>> byTopic = new ConcurrentHashMap<>();
        private final Set<String> dirty = ConcurrentHashMap.newKeySet();
        private final Set<String> urgent = ConcurrentHashMap.newKeySet();
        private final Queue<PendingSignal> signals = new ConcurrentLinkedQueue<>();
        private final AtomicBoolean flushing = new AtomicBoolean();
        private final AtomicInteger retries = new AtomicInteger();
        private volatile Set<String> types = Set.of();

        private Subscriber(SessionRow session, SessionRpc target)
        {
            this.session = session;
            this.target = target;
        }

        private void mark(String stream)
        {
            Followed followed = this.streams.get(stream);
            (followed != null && followed.provider.isTransient() ? this.urgent : this.dirty).add(stream);
        }

        private synchronized Followed follow(Followed followed)
        {
            Followed previous = this.streams.put(followed.stream, followed);
            if(previous != null)
            {
                this.unindex(previous);
            }

            this.byTopic.computeIfAbsent(followed.topic, ignored -> ConcurrentHashMap.newKeySet()).add(followed.stream);
            return previous;
        }

        private synchronized Followed unfollow(String stream)
        {
            Followed followed = this.streams.remove(stream);
            if(followed != null)
            {
                this.unindex(followed);
            }

            return followed;
        }

        private synchronized void clear()
        {
            this.streams.clear();
            this.byTopic.clear();
        }

        private void unindex(Followed followed)
        {
            this.byTopic.computeIfPresent(followed.topic, (ignored, names) ->
            {
                names.remove(followed.stream);
                return names.isEmpty() ? null : names;
            });
        }
    }

    /**
     * Determines whether the specified subscriber is following the opened stream
     * on the same topic.
     *
     * @param subscriber the subscriber whose followed streams are checked
     * @param stream the opened stream to compare against the subscriber's followed streams
     * @return true if the subscriber is following the stream and the followed topic matches the opened stream topic; false otherwise
     */
    private static boolean isFollowing(Subscriber subscriber, Opened stream)
    {
        Followed existing = subscriber.streams.get(stream.cursor().stream());
        return existing != null && existing.topic.equals(stream.topic());
    }

    /**
     * Retrieves the latest head positions for the streams associated with the opened cursors.
     *
     * @param session the session row used when requesting stream head positions from providers
     * @param opened the opened stream cursors whose stream identifiers are grouped by provider
     * @return a map of stream identifiers to their latest head positions, or an empty map if no streams are opened
     */
    private static Map<String, Long> heads(SessionRow session, List<Opened> opened)
    {
        if(opened.isEmpty())
        {
            return Map.of();
        }

        Map<UpdateStreamProviderInterface, List<String>> byProvider = new LinkedHashMap<>();
        opened.forEach(stream -> byProvider.computeIfAbsent(stream.provider(), ignored -> new ArrayList<>()).add(stream.cursor().stream()));
        Map<String, Long> heads = new HashMap<>();
        byProvider.forEach((provider, streams) -> heads.putAll(provider.heads(session, streams)));
        return heads;
    }

    /**
     * Opens the requested update streams for the specified session and method.
     *
     * @param session the session for which the streams are opened
     * @param cursors the update cursors identifying the streams and optional positions to open
     * @param method the method name or context used when opening each stream
     * @return the opened stream descriptors, or an empty list if no cursors are provided
     */
    private static List<Opened> open(SessionRow session, List<UpdateCursor> cursors, String method)
    {
        if(cursors == null || cursors.isEmpty())
        {
            return List.of();
        }

        if(cursors.size() > ProtocolConstant.UPDATES_MAX_STREAMS.getInt())
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "Too many streams in one call", Map.of("max",
                    ProtocolConstant.UPDATES_MAX_STREAMS.getInt()));
        }

        Set<String> seen = new HashSet<>();
        List<Opened> opened = new ArrayList<>(cursors.size());
        for(UpdateCursor cursor : cursors)
        {
            if(cursor == null || cursor.stream() == null || !seen.add(cursor.stream()) || (cursor.after() != null && cursor.after() < 0))
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Every stream is named once, with a position of at least 0");
            }

            UpdateStreamProviderInterface provider = provider(cursor.stream());
            try
            {
                opened.add(new Opened(cursor, provider, provider.open(session, cursor, method)));
            }
            catch(SocialboxException e)
            {
                if(!UpdateStreams.isProfile(cursor.stream()) || !e.is(StandardError.PEER_NOT_FOUND))
                {
                    throw e;
                }
            }
        }

        return opened;
    }

    /**
     * Reads every opened stream once.
     *
     * @param checkAhead Whether to check cursors beyond the head (once per call is enough, as a position only grows).
     */
    private static List<UpdatePage> read(SessionRow session, List<Opened> opened, Set<String> types, int limit, boolean checkAhead)
    {
        Map<String, Long> heads = heads(session, opened.stream().filter(stream -> stream.cursor().after() == null).toList());

        // Streams with a position are read together per provider, so many spaces cost a few statements, not a few each
        Map<UpdateStreamProviderInterface, Map<String, Long>> byProvider = new LinkedHashMap<>();
        opened.stream().filter(stream -> stream.cursor().after() != null).forEach(stream -> byProvider.computeIfAbsent(stream.provider(),
                ignored -> new LinkedHashMap<>()).put(stream.cursor().stream(), stream.cursor().after()));
        Map<String, UpdatePage> read = new HashMap<>();
        byProvider.forEach((provider, after) ->
        {
            List<UpdatePage> answered = provider.reads(session, after, limit, types);
            int index = 0;
            for(String name : after.keySet())
            {
                read.put(name, answered.get(index++));
            }
        });

        if(checkAhead)
        {
            List<Opened> empty = opened.stream().filter(stream -> stream.cursor().after() != null && stream.cursor().after() > 0 &&
                    read.get(stream.cursor().stream()).items().isEmpty() && !read.get(stream.cursor().stream()).reset()).toList();
            heads(session, empty).forEach((name, head) ->
            {
                UpdatePage page = read.get(name);
                if(page.after() > head)
                {
                    read.put(name, new UpdatePage(name, page.after(), List.of(), head, false, true, page.floor(), null));
                }
            });
        }

        List<UpdatePage> pages = new ArrayList<>(opened.size());
        for(Opened stream : opened)
        {
            String name = stream.cursor().stream();
            if(stream.cursor().after() == null)
            {
                long head = heads.getOrDefault(name, 0L);
                pages.add(new UpdatePage(name, head, List.of(), head, false, false, null, null));
            }
            else
            {
                pages.add(read.get(name));
            }
        }

        return pages;
    }

    /**
     * Reads an update page from the specified stream provider and optionally checks whether
     * the requested position is ahead of the current stream head.
     *
     * @param provider the update stream provider used to read the page and query the stream head
     * @param session the session context used for the read operation
     * @param name the name of the update stream to read from
     * @param after the position after which updates should be read
     * @param limit the maximum number of updates to return
     * @param types the update types to include, or an empty set to include all supported types
     * @param checkAhead whether to verify an empty non-reset page against the stream head when {@code after} is greater than zero
     * @return the update page read from the provider, or an ahead-of-head page when the requested position is beyond the current stream head
     */
    private static UpdatePage readFrom(UpdateStreamProviderInterface provider, SessionRow session, String name, long after, int limit, Set<String> types, boolean checkAhead)
    {
        UpdatePage page = provider.read(session, name, after, limit, types);
        if(checkAhead && after > 0 && page.items().isEmpty() && !page.reset())
        {
            long head = provider.head(session, name);
            if(after > head)
            {
                return new UpdatePage(name, after, List.of(), head, false, true, page.floor(), null);
            }
        }

        return page;
    }

    /**
     * Schedules a flush operation for the specified subscriber when there is pending
     * dirty state or pending signals and no flush is currently in progress.
     *
     * @param subscriber the subscriber whose pending state should be flushed
     */
    private static void schedule(Subscriber subscriber)
    {
        if((!subscriber.urgent.isEmpty() || !subscriber.dirty.isEmpty() || !subscriber.signals.isEmpty()) && subscriber.flushing.compareAndSet(false, true))
        {
            Thread.ofVirtual().name("socialbox-push").start(() -> flush(subscriber));
        }
    }

    /**
     * Flushes pending stream updates and queued signals for the specified subscriber.
     * <p>
     * Processes dirty streams until there is no more pending work, the subscriber is removed,
     * the target cannot currently accept pushes, or a retry is required after a read or send
     * failure. The subscriber session is validated before pushing updates and is touched while
     * an active connection is being served to prevent expiration during delivery.
     *
     * @param subscriber the subscriber whose pending signals and stream updates are to be flushed
     */
    private static void flush(Subscriber subscriber)
    {
        boolean blocked = false;
        try
        {
            int limit = ProtocolConstant.MAX_PAGE.getInt();
            while(true)
            {
                sendSignals(subscriber);
                Iterator<String> iterator = (subscriber.urgent.isEmpty() ? subscriber.dirty : subscriber.urgent).iterator();
                if(!iterator.hasNext())
                {
                    return;
                }

                String stream = iterator.next();
                iterator.remove();
                Followed followed = subscriber.streams.get(stream);
                if(followed == null)
                {
                    continue;
                }

                if(!subscriber.target.isListening() || SessionManager.isExpired(subscriber.session))
                {
                    remove(subscriber);
                    return;
                }

                if(subscriber.target.isConnected())
                {
                    SessionManager.touchSession(subscriber.session);
                }

                if(!subscriber.target.canPush())
                {
                    subscriber.mark(stream);
                    blocked = true;
                    return;
                }

                UpdatePage page;
                try
                {
                    page = readFrom(followed.provider, subscriber.session, stream, followed.cursor, limit, subscriber.types, true);
                }
                catch(RuntimeException e)
                {
                    log.debug("Failed to read an update stream for a push", e);
                    retryLater(subscriber, stream);
                    continue;
                }

                if(subscriber.streams.get(stream) != followed)
                {
                    // Ended or subscribed again while the page was read
                    continue;
                }

                if(!page.isEmpty() && !send(subscriber, page, !followed.provider.isTransient()))
                {
                    retryLater(subscriber, stream);
                    continue;
                }

                followed.cursor = page.cursor();
                subscriber.retries.set(0);
                if(page.more())
                {
                    subscriber.mark(stream);
                }
            }
        }
        finally
        {
            subscriber.flushing.set(false);
            if(!blocked || subscriber.target.canPush())
            {
                schedule(subscriber);
            }
        }
    }

    /**
     * Sends all pending signals for the specified subscriber.
     *
     * @param subscriber the subscriber whose pending signals are to be sent
     */
    private static void sendSignals(Subscriber subscriber)
    {
        PendingSignal pending;
        while((pending = subscriber.signals.poll()) != null)
        {
            if(ChatSignal.ENDED.equals(pending.signal().type()))
            {
                send(subscriber, new UpdatePage(pending.stream(), 0, List.of(), 0, false, false, null, pending.signal()), false);
                continue;
            }

            Followed followed = subscriber.streams.get(pending.stream());
            // Typing can be missed, so it leaves the rest of the push window to messages and calls
            if(followed != null && !(ChatSignal.TYPING.equals(pending.signal().type()) && subscriber.target.isBusy()))
            {
                long cursor = followed.cursor;
                send(subscriber, new UpdatePage(followed.stream, cursor, List.of(), cursor, false, false, null, pending.signal()), false);
            }
        }
    }

    /**
     * Sends an update page to the subscriber target.
     *
     * @param subscriber the subscriber whose target receives the update
     * @param page the update page to send
     * @param durable true to apply a transient store barrier before sending; false otherwise
     * @return true if the update was pushed successfully; false if the push failed or threw a runtime exception
     */
    private static boolean send(Subscriber subscriber, UpdatePage page, boolean durable)
    {
        try
        {
            if(durable)
            {
                TransientStore.barrier();
            }

            return subscriber.target.push(page);
        }
        catch(RuntimeException e)
        {
            log.debug("Failed to push an update", e);
            return false;
        }
    }

    /**
     * Marks a stream due again and flushes it after a pause that doubles with each failure in a row (up to 30 s),
     * with jitter, so that after a database outage subscribers do not all retry in the same instant.
     */
    private static void retryLater(Subscriber subscriber, String stream)
    {
        int attempt = Math.min(subscriber.retries.getAndIncrement(), 5);
        long delay = Math.min(30_000L, 1000L << attempt);
        delay = delay / 2 + ThreadLocalRandom.current().nextLong(delay / 2 + 1);
        RETRIES.schedule(() ->
        {
            subscriber.mark(stream);
            schedule(subscriber);
        }, delay, TimeUnit.MILLISECONDS);
    }

    /**
     * Flushes what a session's subscription held back while its listener could not take pushes.
     *
     * @param target The session's RPC side, which can take pushes again.
     */
    public static void resume(SessionRpc target)
    {
        Subscriber subscriber = BY_SESSION.get(target.getSession().getUuid());
        if(subscriber != null)
        {
            schedule(subscriber);
        }
    }

    /**
     * Removes the specified subscriber from the session registry and unregisters
     * the subscriber from all associated topics.
     *
     * @param subscriber the subscriber to remove
     */
    private static void remove(Subscriber subscriber)
    {
        BY_SESSION.remove(subscriber.session.getUuid(), subscriber);
        removeTopics(subscriber);
    }

    /**
     * Removes the specified subscriber from all topics to which it is currently
     * subscribed, then clears the subscriber's stored subscription and dirty state.
     *
     * @param subscriber the subscriber whose topic registrations and state are to be cleared
     */
    private static void removeTopics(Subscriber subscriber)
    {
        for(String topic : List.copyOf(subscriber.byTopic.keySet()))
        {
            removeFromTopic(topic, subscriber);
        }

        subscriber.clear();
        subscriber.dirty.clear();
        subscriber.urgent.clear();
    }

    /**
     * Removes the specified subscriber from the subscriber set associated with the given topic.
     * If the topic has no remaining subscribers after removal, the topic entry is removed.
     *
     * @param topic the topic from which the subscriber should be removed
     * @param subscriber the subscriber to remove from the topic
     */
    private static void removeFromTopic(String topic, Subscriber subscriber)
    {
        TOPICS.computeIfPresent(topic, (ignored, subscribers) ->
        {
            subscribers.remove(subscriber);
            return subscribers.isEmpty() ? null : subscribers;
        });
    }
}
