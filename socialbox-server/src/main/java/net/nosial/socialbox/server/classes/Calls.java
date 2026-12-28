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
import net.nosial.socialbox.classes.P2pRules;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.cryptography.P2pCryptography;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.p2p.P2pControlType;
import net.nosial.socialbox.enums.p2p.P2pEnvelopeType;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatSignal;
import net.nosial.socialbox.objects.p2p.P2pCall;
import net.nosial.socialbox.objects.p2p.P2pControl;
import net.nosial.socialbox.objects.p2p.P2pEnvelope;
import net.nosial.socialbox.objects.p2p.P2pSignal;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.configuration.P2pConfiguration;
import net.nosial.socialbox.server.objects.SessionRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class Calls
{
    private static final long MAX_MAILBOX_BYTES = 1024L * 1024;
    private static final int MAX_CONTROLS = 256;
    private static final Logger log = LoggerFactory.getLogger(Calls.class);
    private static final int MAX_SESSION_CONTROLS = 16;
    private static final Object[] LOCKS = new Object[256];
    private static final Cache<String, Mailbox> MAILBOXES = Caffeine.newBuilder().maximumSize(500_000).expireAfterAccess(Duration.ofMinutes(10)).build();
    private static final Map<String, Call> CALLS = new ConcurrentHashMap<>();
    private static final long ANNOUNCE_INTERVAL = 1000;
    private static final Map<String, Long> ANNOUNCED = new ConcurrentHashMap<>();
    private static final Set<String> ANNOUNCING = ConcurrentHashMap.newKeySet();
    private static final ScheduledExecutorService SWEEPER = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("socialbox-calls").daemon().factory());

    static
    {
        for(int i = 0; i < LOCKS.length; i++)
        {
            LOCKS[i] = new Object();
        }
    }

    private Calls()
    {
    }

    /**
     * Starts ending the places of devices that stopped sending heartbeats.
     */
    public static void start()
    {
        SWEEPER.scheduleWithFixedDelay(Calls::sweep, 5, 5, TimeUnit.SECONDS);
    }

    /**
     * Returns the topic of a session's mailbox for a group call at this origin.
     *
     * @param scope The scope.
     * @param session The session.
     * @return The topic.
     */
    public static String callTopic(String scope, UUID session)
    {
        return "p2p-call:" + scope + "/" + session;
    }

    /**
     * Puts an envelope into an account's mailbox and wakes its sessions, the ones that sleep too when it is a ring.
     *
     * @param accountUuid The account.
     * @param envelope The envelope, stamped with its sender.
     */
    public static void deliverToAccount(UUID accountUuid, P2pEnvelope envelope)
    {
        mailbox(UpdateHub.topic(UpdateStreams.P2P, accountUuid)).append(envelope, envelope.sender());
        UpdateHub.changed(accountUuid, UpdateStreams.P2P);
        if(envelope.type() == P2pEnvelopeType.RING)
        {
            PushWakes.ring(accountUuid);
        }
    }

    /**
     * Reads a mailbox after a position.
     *
     * @param topic The mailbox's topic.
     * @param stream The stream's name, for the page.
     * @param after The position.
     * @param limit The most envelopes.
     * @return The page.
     */
    public static UpdatePage read(String topic, String stream, long after, int limit)
    {
        return mailbox(topic).read(stream, after, limit);
    }

    /**
     * Returns a mailbox's position.
     *
     * @param topic The mailbox's topic.
     * @return The position.
     */
    public static long head(String topic)
    {
        return mailbox(topic).head();
    }

    /**
     * Returns the mailbox of a topic, created if there is none.
     *
     * @param topic The topic.
     * @return The mailbox.
     */
    private static Mailbox mailbox(String topic)
    {
        return MAILBOXES.get(topic, ignored -> new Mailbox());
    }

    /**
     * Returns how long envelopes are kept in a mailbox.
     *
     * @return The time (ms).
     */
    private static long ringTtl()
    {
        return ProtocolConstant.P2P_RING_TTL.getValue();
    }

    /**
     * Returns how often a device in a call has to speak.
     *
     * @return The interval (ms).
     */
    private static long heartbeat()
    {
        return ProtocolConstant.P2P_HEARTBEAT.getValue();
    }

    /**
     * One recipient's envelopes, oldest first, bounded in count, bytes and age. A sender holding more than a quarter of
     * the mailbox loses its own oldest envelopes, so one flooding sender cannot push out everyone else's offers and
     * candidates.
     */
    private static final class Mailbox
    {
        private final ArrayDeque<P2pEnvelope> items = new ArrayDeque<>();
        private final ArrayDeque<Object> owners = new ArrayDeque<>();
        private final Map<Object, long[]> shares = new HashMap<>();
        private long next = 1;
        private long bytes;

        /**
         * Appends an envelope.
         *
         * @param envelope The envelope.
         * @param owner Who sent it, the session in a group call or the account in a direct chat.
         */
        synchronized void append(P2pEnvelope envelope, Object owner)
        {
            long now = System.currentTimeMillis();
            P2pEnvelope stamped = envelope.stamped(envelope.sender(), this.next++, now);
            this.items.addLast(stamped);
            this.owners.addLast(owner);
            this.bytes += stamped.size();
            long[] share = this.shares.computeIfAbsent(owner, ignored -> new long[2]);
            share[0]++;
            share[1] += stamped.size();
            int max = Configuration.getP2pConfiguration().mailboxMax();
            if(share[0] > max / 4 || share[1] > MAX_MAILBOX_BYTES / 4)
            {
                this.removeOldestOf(owner);
            }

            while(!this.items.isEmpty() && (this.items.size() > max || this.bytes > MAX_MAILBOX_BYTES || this.items.peekFirst().time() < now - ringTtl()))
            {
                this.removeFirst();
            }
        }

        /**
         * Removes the oldest envelope.
         */
        private void removeFirst()
        {
            this.forget(this.owners.removeFirst(), this.items.removeFirst());
        }

        /**
         * Removes the oldest envelope of a sender.
         *
         * @param owner Who sent it.
         */
        private void removeOldestOf(Object owner)
        {
            Iterator<P2pEnvelope> envelopes = this.items.iterator();
            for(Iterator<Object> iterator = this.owners.iterator(); iterator.hasNext(); )
            {
                P2pEnvelope envelope = envelopes.next();
                if(Objects.equals(iterator.next(), owner))
                {
                    iterator.remove();
                    envelopes.remove();
                    this.forget(owner, envelope);
                    return;
                }
            }
        }

        /**
         * Takes a removed envelope out of the mailbox's size and its sender's share.
         *
         * @param owner Who sent it.
         * @param envelope The envelope.
         */
        private void forget(Object owner, P2pEnvelope envelope)
        {
            this.bytes -= envelope.size();
            long[] share = this.shares.get(owner);
            if(--share[0] == 0)
            {
                this.shares.remove(owner);
            }
            else
            {
                share[1] -= envelope.size();
            }
        }

        /**
         * Returns the position of the newest envelope.
         *
         * @return The position, 0 if there never was one.
         */
        synchronized long head()
        {
            return this.next - 1;
        }

        /**
         * Reads the envelopes after a position, dropping those too old to matter.
         *
         * @param stream The stream the page is for.
         * @param after The position to read after.
         * @param limit How many envelopes the page holds at most.
         * @return The page, which starts again from what is kept if the position is unknown or its envelopes are gone.
         */
        synchronized UpdatePage read(String stream, long after, int limit)
        {
            long now = System.currentTimeMillis();
            while(!this.items.isEmpty() && this.items.peekFirst().time() < now - ringTtl())
            {
                this.removeFirst();
            }

            long head = this.next - 1;
            long oldest = this.items.isEmpty() ? this.next : this.items.peekFirst().position();
            // A position this mailbox never gave out, or one whose envelopes are gone, starts again from what is kept
            boolean reset = after > head || (after < oldest - 1 && after != 0);
            long from = reset ? 0 : after;
            List<Object> page = new ArrayList<>();
            for(P2pEnvelope envelope : this.items)
            {
                if(envelope.position() > from)
                {
                    if(page.size() >= limit)
                    {
                        break;
                    }

                    page.add(envelope);
                }
            }

            long cursor = page.isEmpty() ? (reset ? head : Math.max(after, from)) : ((P2pEnvelope) page.getLast()).position();
            return new UpdatePage(stream, after, page, cursor, cursor < head, reset, null, null);
        }
    }

    /**
     * What one scope's group call holds. A public scope's settings and controls were checked here, so the call keeps
     * the current settings and the latest controls. A private scope's are sealed and only members can tell which of
     * them its rules allow, so the call keeps each session's latest settings and controls, and a member's junk cannot
     * push out the moderators'.
     */
    private static final class Call
    {
        private final String scope;
        private final UUID callUuid;
        private final long started;
        private P2pEnvelope settings;
        private final Map<UUID, Participant> participants = new LinkedHashMap<>();
        private final ArrayDeque<P2pEnvelope> controls = new ArrayDeque<>();
        private final Map<UUID, Sealed> sealed = new LinkedHashMap<>();

        /**
         * Starts a call.
         *
         * @param scope The scope it is in.
         * @param callUuid Its identifier.
         * @param started When it started (ms).
         */
        private Call(String scope, UUID callUuid, long started)
        {
            this.scope = scope;
            this.callUuid = callUuid;
            this.started = started;
        }

        /**
         * Returns a session's sealed settings and controls, newest last, keeping those of at most twice the most
         * participants. The ones of sessions that left are kept while there is room, so a moderator's mute outlives
         * its stay.
         *
         * @param session The session.
         * @param maxParticipants How many participants the call takes at most.
         * @return What is kept of the session.
         */
        private Sealed sealed(UUID session, int maxParticipants)
        {
            Sealed kept = this.sealed.remove(session);
            this.sealed.put(session, kept == null ? new Sealed() : kept);
            for(Iterator<UUID> iterator = this.sealed.keySet().iterator(); this.sealed.size() > 2 * maxParticipants && iterator.hasNext(); )
            {
                if(!this.participants.containsKey(iterator.next()))
                {
                    iterator.remove();
                }
            }

            return this.sealed.get(session);
        }

        /**
         * Lists the call's settings, the sealed ones newest first.
         *
         * @return The settings.
         */
        private List<P2pEnvelope> settingsList()
        {
            List<P2pEnvelope> list = new ArrayList<>();
            this.sealed.values().stream().map(Sealed::settings).filter(Objects::nonNull)
                    .sorted(Comparator.comparingLong(P2pEnvelope::time).reversed()).forEach(list::add);
            if(this.settings != null)
            {
                list.add(this.settings);
            }

            return list;
        }

        /**
         * Lists the call's controls, oldest first.
         *
         * @return The controls.
         */
        private List<P2pEnvelope> controlsList()
        {
            List<P2pEnvelope> list = new ArrayList<>(this.controls);
            this.sealed.values().forEach(kept -> list.addAll(kept.controls()));
            list.sort(Comparator.comparingLong(P2pEnvelope::time));
            return list;
        }
    }

    /**
     * One session's sealed settings and controls in a private scope's call.
     */
    private static final class Sealed
    {
        private P2pEnvelope settings;
        private final ArrayDeque<P2pEnvelope> controls = new ArrayDeque<>();

        /**
         * Returns the session's latest settings.
         *
         * @return The settings, null if it sent none.
         */
        P2pEnvelope settings()
        {
            return this.settings;
        }

        /**
         * Returns the session's controls.
         *
         * @return The controls, oldest first.
         */
        ArrayDeque<P2pEnvelope> controls()
        {
            return this.controls;
        }
    }

    /**
     * A device in a group call, named by its session at this origin.
     *
     * @param session The session, which routes its directed envelopes.
     * @param account The account in a public scope, null in a private one.
     * @param network The network it called from, null when exempt from limits.
     * @param join The device's latest join.
     * @param seen When it last spoke (ms).
     */
    private record Participant(UUID session, PeerAddress account, String network, P2pEnvelope join, long seen)
    {
        /**
         * Returns the participant as one that spoke just now.
         *
         * @return The participant.
         */
        Participant seenNow()
        {
            return new Participant(this.session, this.account, this.network, this.join, System.currentTimeMillis());
        }
    }

    /**
     * What a scope's own rules say of an account, for a public scope's checks.
     *
     * @param state The scope's governance.
     * @param member Whether the account is a member that may join its call.
     * @param mayPost Whether it may post, which starting a call needs.
     */
    public record Standing(SpaceStateInterface state, boolean member, boolean mayPost)
    {
    }

    /**
     * Takes a group call's envelopes from a session, checks every one before any is applied, and passes them on. A
     * public scope's broadcast envelopes carry signals in the clear, each signed by the calling session and decided
     * with the scope's rules; a private scope's are sealed, and only the anonymous sessions in the call take part.
     *
     * @param session The calling session.
     * @param scope The scope, hosted here.
     * @param isPrivate Whether the scope is private.
     * @param standing The calling account's standing in a public scope, null for a private one.
     * @param network The network the session calls from, null when exempt from limits.
     * @param envelopes The envelopes.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS, FORBIDDEN, INVALID_SIGNATURE, P2P_CALL_ACTIVE, P2P_CALL_FULL
     * or P2P_CALL_NOT_FOUND.
     */
    public static void signal(SessionRow session, String scope, boolean isPrivate, Standing standing, String network, List<P2pEnvelope> envelopes)
    {
        int maxParticipants = Configuration.getLimitsConfiguration().getInt(ServerProperty.P2P_MAX_PARTICIPANTS);
        P2pConfiguration policy = Configuration.getP2pConfiguration();
        List<Runnable> afterwards = new ArrayList<>();
        synchronized(LOCKS[Math.floorMod(scope.hashCode(), LOCKS.length)])
        {
            Call call = CALLS.get(scope);
            Call draft = call;
            boolean present = call != null && call.participants.containsKey(session.getUuid());
            PeerAddress sender = isPrivate ? null : session.getAddress();
            if(!isPrivate && (sender == null || session.isHost()))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "Accounts take part in a public scope's call");
            }

            // Every envelope is checked against the call as the ones before it leave it, before anything changes
            for(P2pEnvelope envelope : envelopes)
            {
                if(envelope.type() == P2pEnvelopeType.RING || envelope.sender() != null || envelope.position() != 0 ||
                        (isPrivate == (envelope.signal() != null) && !envelope.isDirected()))
                {
                    throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, isPrivate ? "A private scope's envelopes are sealed" :
                            "A public scope's broadcast envelopes carry their signals in the clear");
                }

                if(envelope.type() == P2pEnvelopeType.JOIN)
                {
                    if(draft != null && !draft.callUuid.equals(envelope.callUuid()))
                    {
                        throw new SocialboxException(StandardError.P2P_CALL_ACTIVE, "The scope has a call already", Map.of("call_uuid", draft.callUuid.toString()));
                    }

                    if(!isPrivate)
                    {
                        checkPublicJoin(session, standing, envelope, draft == null);
                    }

                    if(draft == null)
                    {
                        draft = new Call(scope, envelope.callUuid(), System.currentTimeMillis());
                    }

                    if(!draft.participants.containsKey(session.getUuid()) && draft.participants.size() >= maxParticipants)
                    {
                        throw new SocialboxException(StandardError.P2P_CALL_FULL, "The call is full");
                    }

                    if(!draft.participants.containsKey(session.getUuid()) && isCrowded(draft, sender, network, policy))
                    {
                        throw new SocialboxException(StandardError.P2P_CALL_FULL, "The call has as many devices of this account or network as it takes");
                    }

                    present = true;
                    continue;
                }

                if(draft == null || !draft.callUuid.equals(envelope.callUuid()) || !present)
                {
                    throw new SocialboxException(StandardError.P2P_CALL_NOT_FOUND, "The session is in no such call");
                }

                if(envelope.isDirected() && (envelope.route() == null || !draft.participants.containsKey(envelope.route())))
                {
                    throw new SocialboxException(StandardError.P2P_CALL_NOT_FOUND, "A directed envelope routes to a session in the call");
                }

                if(!isPrivate && !envelope.isDirected())
                {
                    checkPublicSignal(session, standing, envelope);
                }

                present &= envelope.type() != P2pEnvelopeType.LEAVE;
            }

            // Applied in order, now that all of them hold
            Call target = call == null ? draft : call;
            boolean changed = false;
            for(P2pEnvelope envelope : envelopes)
            {
                P2pEnvelope stamped = envelope.stamped(sender, 0, System.currentTimeMillis());
                switch(envelope.type())
                {
                    case JOIN ->
                    {
                        if(call == null)
                        {
                            CALLS.put(scope, target);
                            call = target;
                        }

                        if(target.settings == null)
                        {
                            target.settings = stamped;
                        }

                        target.participants.put(session.getUuid(), new Participant(session.getUuid(), sender, network, stamped, System.currentTimeMillis()));
                        changed = true;
                    }
                    case LEAVE ->
                    {
                        target.participants.remove(session.getUuid());
                        changed = true;
                    }
                    case SETTINGS ->
                    {
                        if(isPrivate)
                        {
                            target.sealed(session.getUuid(), maxParticipants).settings = stamped;
                        }
                        else
                        {
                            target.settings = stamped;
                        }
                    }
                    case CONTROL ->
                    {
                        ArrayDeque<P2pEnvelope> controls = isPrivate ? target.sealed(session.getUuid(), maxParticipants).controls : target.controls;
                        controls.addLast(stamped);
                        while(controls.size() > (isPrivate ? MAX_SESSION_CONTROLS : MAX_CONTROLS))
                        {
                            controls.removeFirst();
                        }

                        changed |= !isPrivate && removeTarget(target, envelope.signal().payload().control());
                    }
                    default ->
                    {
                    }
                }

                target.participants.computeIfPresent(session.getUuid(), (ignored, participant) -> participant.seenNow());
                if(envelope.type() == P2pEnvelopeType.HEARTBEAT)
                {
                    // A heartbeat only keeps the device's place, so nobody else needs it
                    continue;
                }

                if(envelope.isDirected())
                {
                    String topic = callTopic(scope, envelope.route());
                    mailbox(topic).append(stamped, session.getUuid());
                    afterwards.add(() -> UpdateHub.changed(topic));
                }
                else
                {
                    for(UUID other : target.participants.keySet())
                    {
                        if(!other.equals(session.getUuid()))
                        {
                            String topic = callTopic(scope, other);
                            mailbox(topic).append(stamped, session.getUuid());
                            afterwards.add(() -> UpdateHub.changed(topic));
                        }
                    }
                }
            }

            if(target != null && target.participants.isEmpty())
            {
                CALLS.remove(scope, target);
            }

            if(changed)
            {
                afterwards.add(() -> announce(scope));
            }
        }

        afterwards.forEach(Runnable::run);
    }

    /**
     * Returns a scope's current call.
     *
     * @param scope The scope.
     * @return The call, null when it has none.
     */
    public static P2pCall get(String scope)
    {
        synchronized(LOCKS[Math.floorMod(scope.hashCode(), LOCKS.length)])
        {
            Call call = CALLS.get(scope);
            if(call == null)
            {
                return null;
            }

            return new P2pCall(call.scope, call.callUuid, call.started, call.settingsList(),
                    call.participants.values().stream().map(Participant::join).toList(), call.controlsList());
        }
    }

    /**
     * Returns whether a session is in a scope's call, so it may follow its mailbox there.
     *
     * @param scope The scope.
     * @param session The session.
     * @return True if it is.
     */
    public static boolean isParticipant(String scope, UUID session)
    {
        synchronized(LOCKS[Math.floorMod(scope.hashCode(), LOCKS.length)])
        {
            Call call = CALLS.get(scope);
            return call != null && call.participants.containsKey(session);
        }
    }

    /**
     * Checks a public scope's join, which is signed now by the calling session, names that session for its routes and
     * is allowed by the scope's rules.
     *
     * @param session The calling session.
     * @param standing The account's standing in the scope.
     * @param envelope The join.
     * @param starts Whether it starts the call.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if it is malformed or names another session, FORBIDDEN if
     * the rules refuse it.
     */
    private static void checkPublicJoin(SessionRow session, Standing standing, P2pEnvelope envelope, boolean starts)
    {
        P2pSignal signal = checkAuthor(session, envelope);
        if(!session.getUuid().equals(signal.payload().sessionUuid()))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A join names the session that sends it");
        }

        String refusal = P2pRules.checkJoin(standing.state(), signal.from(), standing.member(), standing.mayPost(), starts, signal.payload());
        if(refusal != null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, refusal);
        }
    }

    /**
     * Checks a public scope's broadcast signal other than a join, which is signed now by the calling session. A setting
     * or control must be allowed by the scope's rules.
     *
     * @param session The calling session.
     * @param standing The account's standing in the scope.
     * @param envelope The signal.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if it is malformed, FORBIDDEN if the rules refuse it.
     */
    private static void checkPublicSignal(SessionRow session, Standing standing, P2pEnvelope envelope)
    {
        P2pSignal signal = checkAuthor(session, envelope);
        String refusal = switch(envelope.type())
        {
            case SETTINGS -> P2pRules.checkSettings(standing.state(), signal.from());
            case CONTROL -> P2pRules.checkControl(standing.state(), signal.from(), signal.payload().control());
            default -> null;
        };
        if(refusal != null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, refusal);
        }
    }

    /**
     * Opens a signal sent in the clear and checks that the calling session signed it just now.
     *
     * @param session The calling session.
     * @param envelope The envelope.
     * @return The signal.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if it is malformed.
     */
    private static P2pSignal checkAuthor(SessionRow session, P2pEnvelope envelope)
    {
        P2pSignal signal;
        try
        {
            signal = P2pCryptography.openClear(envelope);
        }
        catch(CryptographyException e)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, e.getMessage());
        }

        Spaces.requireAuthor(session, signal.from(), signal);
        ServerIdentity.requireCurrent(signal.time());
        return signal;
    }

    /**
     * Returns whether a call already has as many devices of an account, or sessions of a network, as one may have.
     *
     * @param call The call.
     * @param account The account, null in a private scope.
     * @param network The network, null when exempt from limits.
     * @param policy The limits.
     * @return True if no more may join.
     */
    private static boolean isCrowded(Call call, PeerAddress account, String network, P2pConfiguration policy)
    {
        long ofAccount = account == null ? 0 : call.participants.values().stream().filter(participant -> account.equals(participant.account())).count();
        long ofNetwork = network == null ? 0 : call.participants.values().stream().filter(participant -> network.equals(participant.network())).count();
        return ofAccount >= policy.maxCallSessionsPerAccount() || ofNetwork >= policy.maxCallSessionsPerNetwork();
    }

    /**
     * Takes a removed participant's devices out of a public call.
     *
     * @param call The call.
     * @param control The control, ignored unless it removes someone.
     * @return True if any left.
     */
    private static boolean removeTarget(Call call, P2pControl control)
    {
        if(control == null || control.type() != P2pControlType.REMOVE)
        {
            return false;
        }

        return call.participants.values().removeIf(participant -> control.target().equals(participant.account()) &&
                (control.targetKey() == null || (participant.join().signal() != null && control.targetKey().equals(participant.join().signal().signer()))));
    }

    /**
     * Ends the places of devices silent for twice {@code p2p_heartbeat}, and the calls nobody is left in.
     */
    private static void sweep()
    {
        try
        {
            removeSilent();
        }
        catch(RuntimeException e)
        {
            // A failure that left here would end the sweeping for good
            log.error("Failed to end the places of silent devices", e);
        }
    }

    /**
     * Removes the devices that were silent too long, and ends the calls they leave empty.
     */
    private static void removeSilent()
    {
        long cutoff = System.currentTimeMillis() - 2 * heartbeat();
        long quiet = System.currentTimeMillis() - ANNOUNCE_INTERVAL;
        ANNOUNCED.values().removeIf(last -> last < quiet);
        for(String scope : List.copyOf(CALLS.keySet()))
        {
            boolean changed;
            synchronized(LOCKS[Math.floorMod(scope.hashCode(), LOCKS.length)])
            {
                Call call = CALLS.get(scope);
                if(call == null)
                {
                    continue;
                }

                changed = false;
                for(Iterator<Participant> iterator = call.participants.values().iterator(); iterator.hasNext(); )
                {
                    if(iterator.next().seen() < cutoff)
                    {
                        iterator.remove();
                        changed = true;
                    }
                }

                if(call.participants.isEmpty())
                {
                    CALLS.remove(scope, call);
                }
            }

            if(changed)
            {
                announce(scope);
            }
        }
    }

    /**
     * Tells the scope's followers that its call started, ended or changed, as a {@code call} signal on its stream. At
     * most one goes out a second per scope, and a change within the second goes out at its end, so a device that joins
     * and leaves in a loop cannot make every follower read the call again and again.
     *
     * @param scope The scope.
     */
    private static void announce(String scope)
    {
        long now = System.currentTimeMillis();
        long[] due = {0};
        ANNOUNCED.compute(scope, (ignored, last) ->
        {
            if(last == null || now - last >= ANNOUNCE_INTERVAL)
            {
                return now;
            }

            due[0] = last + ANNOUNCE_INTERVAL;
            return last;
        });
        if(due[0] == 0)
        {
            UpdateHub.announce(scope, new ChatSignal(scope, null, ChatSignal.CALL, null));
        }
        else if(ANNOUNCING.add(scope))
        {
            SWEEPER.schedule(() ->
            {
                ANNOUNCING.remove(scope);
                announce(scope);
            }, due[0] - now, TimeUnit.MILLISECONDS);
        }
    }
}
