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

package net.nosial.socialbox.client.abstracts;

import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.client.classes.SpaceVouchers;
import net.nosial.socialbox.interfaces.SpaceEntryInterface;
import net.nosial.socialbox.interfaces.SpaceRecordInterface;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.classes.SpaceTimeline;
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.spaces.SpaceLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

public abstract class AbstractSpaceReplay<R extends SpaceRecordInterface, E extends SpaceEntryInterface, S>
{
    private static final long FULL_INTERVAL = 10 * 60_000;

    /**
     * A record whose signature checked out, with what is known of its author and the account and signed time its place is judged by.
     *
     * @param opened The record.
     * @param author The account.
     * @param time The signed time (ms).
     * @param status What is known of the author.
     */
    public record Mark<R>(PrivateSpaceSession.Opened<R> opened, PeerAddress author, long time, AuthorStatus status)
    {
    }

    /**
     * Tells whether a signing key was a session of an account when it signed.
     */
    @FunctionalInterface
    public interface Signers
    {
        /**
         * Returns whether a signing key was a session of an account when it signed.
         *
         * @param account The account.
         * @param signer The signing key.
         * @param time The signed time (ms).
         * @return True if it was.
         */
        boolean isGenuine(PeerAddress account, TypedKey signer, long time);

        /**
         * Returns whether a signing key was a session of an account when it signed a log entry that carries its author's
         * standing, which shows it once the account is gone.
         *
         * @param account The account.
         * @param signer The signing key.
         * @param time The signed time (ms).
         * @param standing The standing, may be null.
         * @return True if it was.
         */
        default boolean isGenuine(PeerAddress account, TypedKey signer, long time, Standing standing)
        {
            return this.isGenuine(account, signer, time);
        }

        /**
         * Returns what tells which entries a compromised session signed before it was taken.
         *
         * @param log Reads the log's entries.
         * @return The vouchers, null if this cannot tell.
         */
        default SpaceVouchers vouchers(Supplier<List<SpaceEntryInterface>> log)
        {
            return null;
        }

        /**
         * Returns what is known of the author of a message, item or vote. Unlike a log entry, one whose author cannot be
         * checked is kept and labelled.
         *
         * @param account The account.
         * @param signer The signing key.
         * @param time The signed time (ms).
         * @param standings The standings the space holds of the key.
         * @return The status, null if the account did not sign it, which drops the record.
         */
        default AuthorStatus statusOf(PeerAddress account, TypedKey signer, long time, List<Standing> standings)
        {
            return this.isGenuine(account, signer, time) ? AuthorStatus.VERIFIED : null;
        }
    }

    private final LongSupplier pinned;
    private final Map<E, Standing> standings = new IdentityHashMap<>();
    private final Map<TypedKey, List<Standing>> signerStandings = new HashMap<>();
    private final Map<E, ReachPass> entryPasses = new IdentityHashMap<>();
    private final Map<PeerAddress, Passed> passes = new HashMap<>();
    private final Map<Long, E> applied = new HashMap<>();
    private boolean pinnedFallback;
    private SpaceVouchers vouchers;
    private TransportException unreachable;
    private final long skew = ProtocolConstant.MAX_CLOCK_SKEW.getValue();
    private long generation = -1;
    private int consumed;
    private long replayed;
    private long lastModseq;
    private int fullReplays;

    private final Map<Long, List<E>> entries = new HashMap<>();
    private final Map<E, Long> entryModseqs = new IdentityHashMap<>();
    private final Map<UUID, R> written = new HashMap<>();
    private final Set<UUID> missing = new HashSet<>();
    private final Map<PeerAddress, List<long[]>> entryMarks = new HashMap<>();
    private final Map<PeerAddress, Long> entryMax = new HashMap<>();
    private long nextSeq;
    private S state;

    private final List<Mark<R>> genuine = new ArrayList<>();
    private final Map<String, Set<PeerAddress>> disagreeing = new HashMap<>();
    private Predicate<SpaceLogHead> heads = head -> true;
    private final Map<PeerAddress, Long> timelyMax = new HashMap<>();
    private long futureAt = Long.MAX_VALUE;

    /**
     * Creates a replay. Where no entry of a seq at or below the pinned one has a signer that can be shown genuine (its
     * author's account is gone), the first one the rules allow is taken, so a gone author no longer stops the log. A
     * genuine entry always wins. An author's server that does not answer counts the same way, and stops the log past the pin.
     * The caller checks {@link #getHash} against the pin whenever
     * {@link #usedPinnedFallback()} is true.
     *
     * @param pinned The seq of the head this account pinned, -1 for none.
     */
    protected AbstractSpaceReplay(LongSupplier pinned)
    {
        this.pinned = pinned;
    }

    /**
     * Returns the hash of the applied entry at a seq.
     *
     * @param seq The seq.
     * @return The hash, null if no entry at that seq was applied.
     */
    public final byte[] getHash(long seq)
    {
        E entry = this.applied.get(seq);
        return entry == null ? null : entry.hash();
    }

    /**
     * Returns why entries the pinned head covers could not be checked, and has the next read replay everything, so they are
     * once the server answers.
     *
     * @return The failure, null if every author's server answered.
     */
    public final TransportException takeUnreachable()
    {
        if(this.unreachable != null)
        {
            this.generation = -1;
        }

        return this.unreachable;
    }

    /**
     * Returns whether the replay took an entry it could not check against its signer, because a head this account
     * pinned covers it.
     *
     * @return True if it did since the last full replay.
     */
    public final boolean usedPinnedFallback()
    {
        return this.pinnedFallback;
    }

    /**
     * Brings the replay up to date with a space session. It fetches the session's new records and replays them, or
     * everything when needed. Holds the session's lock.
     *
     * @param session The session.
     */
    public final void update(PrivateSpaceSession<R> session)
    {
        synchronized(session)
        {
            session.fetch();
            this.compareHeads(session::agrees);
            this.advance(session.getGeneration(), session.size(), session::opened, System.currentTimeMillis());
        }
    }

    /**
     * Brings the replay up to date with a space's records.
     *
     * @param generation The records' generation ({@link PrivateSpaceSession#getGeneration()}). Any change replays
     *                   everything.
     * @param size How many records there are.
     * @param from Returns the records from a position on, in stream order.
     * @param now The reader's time (ms).
     */
    public final void advance(long generation, int size, IntFunction<List<PrivateSpaceSession.Opened<R>>> from, long now)
    {
        try
        {
            boolean extended = this.state != null && generation == this.generation && size >= this.consumed && now - this.replayed < FULL_INTERVAL &&
                    this.extend(size == this.consumed ? List.of() : from.apply(this.consumed), now);
            if(!extended)
            {
                this.replay(from.apply(0), now);
                this.replayed = now;
                this.fullReplays++;
            }

            this.generation = generation;
            this.consumed = size;
        }
        catch(RuntimeException e)
        {
            // Half applied, so start over on the next read
            this.state = null;
            this.generation = -1;
            throw e;
        }
    }

    /**
     * Replays every record from the start.
     */
    private void replay(List<PrivateSpaceSession.Opened<R>> records, long now)
    {
        this.entries.clear();
        this.entryModseqs.clear();
        this.standings.clear();
        this.signerStandings.clear();
        this.entryPasses.clear();
        this.passes.clear();
        this.applied.clear();
        this.pinnedFallback = false;
        this.unreachable = null;
        this.written.clear();
        this.missing.clear();
        this.entryMarks.clear();
        this.entryMax.clear();
        this.genuine.clear();
        this.disagreeing.clear();
        this.nextSeq = 0;
        this.state = this.empty();
        this.lastModseq = Long.MIN_VALUE;
        this.resetLog();
        for(PrivateSpaceSession.Opened<R> opened : records)
        {
            this.index(opened, this.writtenUuid(opened.record()));
        }

        this.replayLog();
        for(PrivateSpaceSession.Opened<R> opened : records)
        {
            Mark<R> mark = this.markAndPass(opened);
            if(mark != null)
            {
                this.genuine.add(mark);
            }
        }

        this.refold(now);
    }

    /**
     * Extends the current state with the supplied opened records, indexing their written UUIDs,
     * replaying pending log entries, deriving marks, and updating judgment state as needed.
     * Returns false when a record depends on a missing written UUID that has not yet been
     * indexed; otherwise applies or refolds the resulting marks according to mod-sequence,
     * replay, timing, skew, and future-bound conditions.
     *
     * @param records the opened records to incorporate into the current state
     * @param now the current timestamp used for timeliness checks and refolding decisions
     * @return true if the records were accepted and processed; false if processing must stop
     * because a required written UUID is missing
     */
    private boolean extend(List<PrivateSpaceSession.Opened<R>> records, long now)
    {
        List<UUID> writtenUuids = new ArrayList<>(records.size());
        for(PrivateSpaceSession.Opened<R> opened : records)
        {
            UUID writtenUuid = this.writtenUuid(opened.record());
            if(writtenUuid != null && !this.written.containsKey(writtenUuid) && this.missing.contains(writtenUuid))
            {
                // An entry was decided without the message or item it acts on
                return false;
            }

            writtenUuids.add(writtenUuid);
        }

        boolean sameModseq = !records.isEmpty() && records.getFirst().modseq() <= this.lastModseq;
        for(int i = 0; i < records.size(); i++)
        {
            this.index(records.get(i), writtenUuids.get(i));
        }

        boolean applied = this.replayLog();
        List<Mark<R>> marks = new ArrayList<>();
        for(PrivateSpaceSession.Opened<R> opened : records)
        {
            Mark<R> mark = this.markAndPass(opened);
            if(mark != null)
            {
                marks.add(mark);
            }
        }

        if(applied || sameModseq || now >= this.futureAt)
        {
            this.genuine.addAll(marks);
            this.refold(now);
            return true;
        }

        for(int i = 0; i < marks.size(); i++)
        {
            Mark<R> mark = marks.get(i);
            if(!mark.status().isProven())
            {
                this.genuine.add(mark);
                this.judge(mark, this.fitsEntries(mark, now), now);
                continue;
            }

            Long bound = this.entryMax.get(mark.author());
            boolean counted = bound == null || bound <= mark.time() + this.skew;
            Long timely = this.timelyMax.get(mark.author());
            if(counted && timely != null && mark.time() < timely - this.skew)
            {
                this.genuine.addAll(marks.subList(i, marks.size()));
                this.refold(now);
                return true;
            }

            this.genuine.add(mark);
            this.judge(mark, counted && mark.time() <= now + this.skew, now);
        }

        return true;
    }

    /**
     * Indexes an opened private space record into the replay state.
     *
     * @param opened the opened private space session record to inspect and index
     * @param writtenUuid the UUID under which the opened record was written, or null if the record should not be tracked as written
     */
    private void index(PrivateSpaceSession.Opened<R> opened, UUID writtenUuid)
    {
        this.lastModseq = Math.max(this.lastModseq, opened.modseq());
        E entry = this.entry(opened.record());
        if(entry != null)
        {
            this.entries.computeIfAbsent(this.seq(entry), seq -> new ArrayList<>()).add(entry);
            this.entryModseqs.put(entry, opened.modseq());
            if(opened.record().pass() != null)
            {
                this.entryPasses.put(entry, opened.record().pass());
            }

            if(opened.record().standing() != null)
            {
                this.standings.put(entry, opened.record().standing());
            }
        }

        Standing standing = opened.record().standing();
        SignedInterface signed = standing == null ? null : this.signed(opened.record());
        if(signed != null && signed.signer() != null && signed.signer().equals(standing.sessionKey()) && signed.verifySignature())
        {
            this.signerStandings.merge(standing.sessionKey(), List.of(standing), AbstractSpaceReplay::span);
        }

        if(writtenUuid != null)
        {
            this.written.putIfAbsent(writtenUuid, opened.record());
        }
    }

    /**
     * A member's scoped pass and when it was signed beside.
     */
    private record Passed(ReachPass pass, long time)
    {
    }

    /**
     * Creates a mark for the opened private-space session and, when the mark is proven, preserves the record pass if
     * the opened record has no entry and is still the currently written record for its UUID.
     *
     * @param opened the opened private-space session to mark and inspect
     * @return the created mark, or {@code null} if no mark could be created
     */
    private Mark<R> markAndPass(PrivateSpaceSession.Opened<R> opened)
    {
        Mark<R> mark = this.mark(opened);
        if(mark != null && mark.status().isProven() && opened.record().entry() == null && opened.record().pass() != null)
        {
            UUID writtenUuid = this.writtenUuid(opened.record());
            if(writtenUuid != null && this.written.get(writtenUuid) == opened.record())
            {
                this.keepPass(mark.author(), mark.time(), opened.record().pass());
            }
        }

        return mark;
    }

    /**
     * Records the supplied reachability pass for the specified account when the pass is not null. If a pass is already
     * held for the account, the pass with the greater or equal timestamp is kept.
     *
     * @param account the peer address associated with the pass
     * @param time the timestamp used to determine whether this pass should replace an existing one
     * @param pass the reachability pass to store, or null to leave the stored pass unchanged
     */
    private void keepPass(PeerAddress account, long time, ReachPass pass)
    {
        if(pass != null)
        {
            this.passes.merge(account, new Passed(pass, time), (held, given) -> given.time() >= held.time() ? given : held);
        }
    }

    /**
     * Returns the newest pass a member put beside what it signed.
     *
     * @param account The member.
     * @return The pass, null for none.
     */
    public final ReachPass passOf(PeerAddress account)
    {
        Passed passed = this.passes.get(account);
        return passed == null ? null : passed.pass();
    }

    /**
     * Combines the supplied standings, orders them by their issued timestamp, and returns the span of the combined list.
     * If the combined list contains two or fewer standings, all standings are returned in issued order.
     * If it contains more than two standings, only the earliest and latest standings are returned.
     *
     * @param held the standings already held
     * @param more the additional standings to include
     * @return the ordered combined standings when there are two or fewer, otherwise a list containing the earliest and latest standings
     */
    private static List<Standing> span(List<Standing> held, List<Standing> more)
    {
        List<Standing> all = new ArrayList<>(held);
        all.addAll(more);
        all.sort(Comparator.comparingLong(Standing::issued));
        return all.size() <= 2 ? all : List.of(all.getFirst(), all.getLast());
    }

    /**
     * Sets what the heads members name in their content are weighed against.
     *
     * @param heads Returns whether this device was served the log a head names.
     */
    public void compareHeads(Predicate<SpaceLogHead> heads)
    {
        this.heads = heads;
    }

    /**
     * Weighs the log head an author named in its content against the log this device was served.
     *
     * @param author The author.
     * @param status What is known of the author, may be null.
     * @param head The head, null if the content names none.
     * @return The status, null for content without a head.
     */
    protected final AuthorStatus witnessed(PeerAddress author, AuthorStatus status, SpaceLogHead head)
    {
        if(status == null || head == null || !head.isWellFormed())
        {
            return null;
        }

        if(!status.isProven() || this.heads.test(head))
        {
            return status;
        }

        this.disagreeing.computeIfAbsent(head.position() + ":" + Base64Url.encode(head.hash()), key -> new HashSet<>()).add(author);
        return AuthorStatus.WITNESS_INVALID;
    }

    /**
     * Returns whether two members read the same log and this device another one, which shows that the origin serves two.
     *
     * @return True if the space is forked.
     */
    public final boolean isForked()
    {
        return this.disagreeing.values().stream().anyMatch(authors -> authors.size() > 1);
    }

    /**
     * Returns the standings the space holds of a signing key.
     *
     * @param signer The key.
     * @return The standings, empty for none.
     */
    protected final List<Standing> standingsOf(TypedKey signer)
    {
        return this.signerStandings.getOrDefault(signer, List.of());
    }

    /**
     * Returns the standings the space holds that name an account, newest first. Whether its server signed them is for the
     * caller to check.
     *
     * @param account The account.
     * @return The standings.
     */
    public final List<Standing> standingsAbout(PeerAddress account)
    {
        return this.signerStandings.values().stream().flatMap(List::stream).filter(standing -> account.equals(standing.address()))
                .sorted(Comparator.comparingLong(Standing::issued).reversed()).toList();
    }

    /**
     * Replays the log from the next seq. Concurrent writers may race for a seq, and the first valid entry in stream
     * order wins.
     *
     * @return Whether an entry was applied.
     */
    private boolean replayLog()
    {
        this.vouchers = null;
        boolean applied = false;
        Set<String> silent = new HashSet<>();
        while(this.entries.containsKey(this.nextSeq))
        {
            S next = null;
            for(E entry : this.entries.get(this.nextSeq))
            {
                UUID acted = this.actedOn(entry);
                R target = acted == null ? null : this.written.get(acted);
                if(acted != null && target == null)
                {
                    this.missing.add(acted);
                }

                next = this.check(entry, target, silent);
                if(next == null && entry == this.entries.get(this.nextSeq).getLast())
                {
                    // No entry of this seq passed the full check; one that a head this account pinned covers is still taken
                    for(E fallback : this.entries.get(this.nextSeq))
                    {
                        UUID fallbackActed = this.actedOn(fallback);
                        next = this.nextSeq > this.pinned.getAsLong() ? null : this.take(this.state, fallback, fallbackActed == null ? null : this.written.get(fallbackActed), false);
                        if(next != null)
                        {
                            entry = fallback;
                            this.pinnedFallback = true;
                            break;
                        }
                    }
                }

                if(next != null)
                {
                    this.applied.put(this.nextSeq, entry);
                    this.applied(entry, this.entryModseqs.getOrDefault(entry, 0L), this.state);
                    this.keepPass(entry.actor(), this.time(entry), this.entryPasses.get(entry));
                    PeerAddress account = this.target(entry);
                    if(account != null)
                    {
                        long time = this.time(entry);
                        this.entryMarks.computeIfAbsent(account, key -> new ArrayList<>()).add(new long[]{this.entryModseqs.getOrDefault(entry, 0L), time});
                        this.entryMax.merge(account, time, Math::max);
                    }

                    break;
                }
            }

            if(next == null)
            {
                break;
            }

            this.state = next;
            this.nextSeq++;
            applied = true;
        }

        return applied;
    }

    /**
     * Returns whether an entry was signed by a session of its actor, or by one that was compromised later and whose
     * revocation vouches for the entry.
     *
     * @param signers Tells the genuine signers.
     * @param entry The entry.
     * @return True if it counts.
     */
    protected final boolean isSigned(Signers signers, E entry)
    {
        if(signers.isGenuine(entry.actor(), entry.signer(), entry.time(), this.standingOf(entry)))
        {
            return true;
        }

        if(this.vouchers == null)
        {
            this.vouchers = signers.vouchers(() -> this.entries.values().stream().flatMap(List::stream).map(SpaceEntryInterface.class::cast).toList());
        }

        return this.vouchers != null && this.vouchers.covers(entry);
    }

    /**
     * Returns the applied entries.
     *
     * @return The log, oldest first.
     */
    public final List<E> getLog()
    {
        List<E> log = new ArrayList<>();
        for(long seq = 0; seq < this.nextSeq; seq++)
        {
            log.add(this.applied.get(seq));
        }

        return log;
    }

    /**
     * Applies an entry whose signer is genuine. Where the signer's server does not answer, an entry the pinned head covers is
     * left for that head to show, which each server is asked for only once.
     *
     * @return The state after it, null if it is not taken.
     * @throws TransportException If the server does not answer and no pinned head covers the entry.
     */
    private S check(E entry, R target, Set<String> silent)
    {
        boolean covered = this.nextSeq <= this.pinned.getAsLong();
        if(covered && silent.contains(entry.actor().domain()))
        {
            return null;
        }

        try
        {
            return this.take(this.state, entry, target, true);
        }
        catch(TransportException e)
        {
            if(!covered)
            {
                throw e;
            }

            silent.add(entry.actor().domain());
            this.unreachable = e;
            this.pinnedFallback = true;
            return null;
        }
    }

    /**
     * Rebuilds the folded mark state from the current entry marks and genuine marks.
     *
     * @param now the current time used for timeliness checks and entry fitting
     */
    private void refold(long now)
    {
        this.resetFold();
        this.timelyMax.clear();
        this.futureAt = Long.MAX_VALUE;
        Map<PeerAddress, SpaceTimeline> timelines = new HashMap<>();
        this.entryMarks.forEach((account, marks) ->
        {
            SpaceTimeline timeline = timelines.computeIfAbsent(account, key -> new SpaceTimeline());
            marks.forEach(mark -> timeline.add(mark[0], mark[1], true));
        });

        for(Mark<R> mark : this.genuine)
        {
            if(mark.status().isProven())
            {
                timelines.computeIfAbsent(mark.author(), key -> new SpaceTimeline()).add(mark.opened().modseq(), mark.time(), false);
            }
        }

        for(Mark<R> mark : this.genuine)
        {
            this.judge(mark, mark.status().isProven() ? timelines.get(mark.author()).isTimely(mark.opened().modseq(), mark.time(), now, this.skew) : this.fitsEntries(mark, now), now);
        }
    }

    /**
     * Determines whether the specified mark fits within the allowed time skew and does not conflict with
     * existing entry marks recorded for the same author.
     *
     * @param mark the mark to evaluate
     * @param now the current timestamp used as the upper bound for skew validation
     * @return true if the mark time is within the allowed skew and no conflicting entry exists for the
     * same author; false otherwise
     */
    private boolean fitsEntries(Mark<R> mark, long now)
    {
        return mark.time() <= now + this.skew && this.entryMarks.getOrDefault(mark.author(), List.of()).stream().noneMatch(entry ->
                entry[0] < mark.opened().modseq() && entry[1] > mark.time() + this.skew);
    }

    /**
     * Evaluates the supplied mark against the current time and timeliness flag.
     *
     * Records the earliest acceptable future time when the mark is beyond the
     * configured clock skew, updates the maximum timely proven mark time for the
     * mark author when applicable, and folds the mark into the current state.
     *
     * @param mark the mark to evaluate and fold into the current state
     * @param timely whether the mark is considered timely
     * @param now the current time used to compare against the mark time
     */
    private void judge(Mark<R> mark, boolean timely, long now)
    {
        if(mark.time() > now + this.skew)
        {
            this.futureAt = Math.min(this.futureAt, mark.time() - this.skew);
        }

        if(timely && mark.status().isProven())
        {
            this.timelyMax.merge(mark.author(), mark.time(), Math::max);
        }

        this.fold(this.state, mark, timely);
    }

    /**
     * Returns the replayed state.
     *
     * @return The state, null before the first read.
     */
    public final S getState()
    {
        return this.state;
    }

    /**
     * Returns how many times everything was replayed from the start, for tests and diagnostics.
     *
     * @return The count.
     */
    public final int getFullReplays()
    {
        return this.fullReplays;
    }

    /**
     * Returns the state of an empty log.
     *
     * @return The state.
     */
    protected abstract S empty();

    /**
     * Forgets what the log replay produced besides the state (the service messages), before a replay from the start.
     */
    protected abstract void resetLog();

    /**
     * Forgets the folded content, before it is folded again.
     */
    protected abstract void resetFold();

    /**
     * Returns the signed object a record's standing belongs to, which is its log entry if it has one.
     *
     * @param record The record.
     * @return The object, or null.
     */
    protected abstract SignedInterface signed(R record);

    /**
     * Returns a record's log entry.
     *
     * @param record The record.
     * @return The entry, or null.
     */
    protected abstract E entry(R record);

    /**
     * Returns an entry's seq.
     *
     * @param entry The entry.
     * @return The seq.
     */
    protected abstract long seq(E entry);

    /**
     * Returns the message or item an entry acts on.
     *
     * @param entry The entry.
     * @return Its id, or null.
     */
    protected abstract UUID actedOn(E entry);

    /**
     * Returns the account an entry acts on (its signed time then bounds that account's records).
     *
     * @param entry The entry.
     * @return The account, or null.
     */
    protected abstract PeerAddress target(E entry);

    /**
     * Returns an entry's signed time.
     *
     * @param entry The entry.
     * @return The time (ms).
     */
    protected abstract long time(E entry);

    /**
     * Returns the id under which entries find a record they act on (the first one in stream order is kept).
     *
     * @param record The record.
     * @return The id, or null if no entry acts on it.
     */
    protected abstract UUID writtenUuid(R record);

    /**
     * Applies an entry if the rules allow it and, when asked, its signer was a session of its actor
     * ({@link #standingOf} may show that). A failure to reach the actor's server is no verdict and is thrown.
     *
     * @param state The state.
     * @param entry The entry.
     * @param target The record it acts on, if known.
     * @param checkSigner Whether the signer must be shown genuine. False only where a pinned head covers the entry and no
     *                    entry of its seq passed the full check.
     * @return The next state, or null if the entry is not valid.
     */
    protected abstract S take(S state, E entry, R target, boolean checkSigner);

    /**
     * Returns the standing the author put beside a log entry.
     *
     * @param entry The entry.
     * @return The standing, null if it carries none.
     */
    protected final Standing standingOf(E entry)
    {
        return this.standings.get(entry);
    }

    /**
     * Called for each entry applied, with the state before it.
     *
     * @param entry The entry.
     * @param modseq Its position in the stream.
     * @param before The state before it.
     */
    protected abstract void applied(E entry, long modseq, S before);

    /**
     * Verifies a content record (its signature, what it belongs to) and finds out what is known of its author.
     *
     * @param opened The record.
     * @return Its mark, or null if it is not genuine content.
     */
    protected abstract Mark<R> mark(PrivateSpaceSession.Opened<R> opened);

    /**
     * Folds a content record, in stream order. Without proof of its author only a new message or item counts.
     *
     * @param state The replayed state.
     * @param mark The record.
     * @param timely Whether its signed time fits its place.
     */
    protected abstract void fold(S state, Mark<R> mark, boolean timely);
}
