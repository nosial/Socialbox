package net.nosial.socialbox.client.abstracts;

import net.nosial.socialbox.interfaces.SpaceRecordInterface;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.classes.SpaceTimeline;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;

public abstract class AbstractSpaceReplay<R extends SpaceRecordInterface, E, S>
{
    /**
     * How long incremental reads go on before everything is replayed again, to see sessions revoked since.
     */
    private static final long FULL_INTERVAL = 10 * 60_000;

    /**
     * A record whose signature and author checked out, with the account and signed time its place is judged by.
     *
     * @param opened The record.
     * @param author The account.
     * @param time The signed time (ms).
     */
    public record Mark<R>(PrivateSpaceSession.Opened<R> opened, PeerAddress author, long time)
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
    }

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
    private final Map<PeerAddress, Long> timelyMax = new HashMap<>();
    private long futureAt = Long.MAX_VALUE;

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
        this.written.clear();
        this.missing.clear();
        this.entryMarks.clear();
        this.entryMax.clear();
        this.genuine.clear();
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
            Mark<R> mark = this.mark(opened);
            if(mark != null)
            {
                this.genuine.add(mark);
            }
        }

        this.refold(now);
    }

    /**
     * Replays the records that arrived since the last read.
     *
     * @return False if everything must be replayed from the start instead.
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
            Mark<R> mark = this.mark(opened);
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
            Long bound = this.entryMax.get(mark.author());
            // A mark that counts (not itself backdated past an entry) and is dated more than the skew before an own
            // record judged timely makes that record no longer timely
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
     * Indexes a record by its log entry and by the message or item that entries may act on.
     */
    private void index(PrivateSpaceSession.Opened<R> opened, UUID writtenUuid)
    {
        this.lastModseq = Math.max(this.lastModseq, opened.modseq());
        E entry = this.entry(opened.record());
        if(entry != null)
        {
            this.entries.computeIfAbsent(this.seq(entry), seq -> new ArrayList<>()).add(entry);
            this.entryModseqs.put(entry, opened.modseq());
        }

        if(writtenUuid != null)
        {
            this.written.putIfAbsent(writtenUuid, opened.record());
        }
    }

    /**
     * Replays the log from the next seq. Concurrent writers may race for a seq, and the first valid entry in stream
     * order wins.
     *
     * @return Whether an entry was applied.
     */
    private boolean replayLog()
    {
        boolean applied = false;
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

                next = this.apply(this.state, entry, target);
                if(next != null)
                {
                    this.applied(entry, this.state);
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
     * Folds every verified record again, judging each by its place among the entries and records of its account.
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
            timelines.computeIfAbsent(mark.author(), key -> new SpaceTimeline()).add(mark.opened().modseq(), mark.time(), false);
        }

        for(Mark<R> mark : this.genuine)
        {
            this.judge(mark, timelines.get(mark.author()).isTimely(mark.opened().modseq(), mark.time(), now, this.skew), now);
        }
    }

    /**
     * Folds one verified record and remembers what later records must not undo.
     */
    private void judge(Mark<R> mark, boolean timely, long now)
    {
        if(mark.time() > now + this.skew)
        {
            this.futureAt = Math.min(this.futureAt, mark.time() - this.skew);
        }

        if(timely)
        {
            this.timelyMax.merge(mark.author(), mark.time(), Math::max);
        }

        this.fold(this.state, mark.opened(), timely);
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
     * Applies an entry if the rules allow it and its signer was a session of its actor.
     *
     * @param state The state.
     * @param entry The entry.
     * @param target The record it acts on, if known.
     * @return The next state, or null if the entry is not valid.
     */
    protected abstract S apply(S state, E entry, R target);

    /**
     * Called for each entry applied, with the state before it.
     *
     * @param entry The entry.
     * @param before The state before it.
     */
    protected abstract void applied(E entry, S before);

    /**
     * Verifies a content record (its signature, its author's session, what it belongs to).
     *
     * @param opened The record.
     * @return Its mark, or null if it is not genuine content.
     */
    protected abstract Mark<R> mark(PrivateSpaceSession.Opened<R> opened);

    /**
     * Folds a verified content record, in stream order.
     *
     * @param state The replayed state.
     * @param opened The record.
     * @param timely Whether its signed time fits its place.
     */
    protected abstract void fold(S state, PrivateSpaceSession.Opened<R> opened, boolean timely);
}
