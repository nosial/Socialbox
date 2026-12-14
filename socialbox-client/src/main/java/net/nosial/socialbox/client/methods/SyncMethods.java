package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.objects.accounts.Heartbeat;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.encoding.LpReader;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.classes.KeyRing;
import net.nosial.socialbox.client.classes.LocalHistory;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.sync.SyncChange;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.sync.SyncEntry;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.sync.SyncWrite;
import com.fasterxml.jackson.core.type.TypeReference;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.UnaryOperator;


public final class SyncMethods extends AbstractMethods
{
    public static final String SESSIONS = FunctionSet.CORE.collection("sessions");
    public static final String SETTINGS = FunctionSet.CORE.collection("settings");
    private static final int MAX_ATTEMPTS = 24;
    private static final int RESTORE_BATCH = 64;
    private static final String REPLICA = "sync-replica";
    private static final long FRESHNESS = 2_000;
    private static final HexFormat HEX = HexFormat.of();

    private final Object lock;
    private final Map<String, Cached> records;
    private final Map<String, Long> heads;
    private volatile List<Heartbeat.CollectionHead> verified = List.of();
    private final Map<String, Long> tombstones;
    private long cursor;
    private volatile long pulled;
    private volatile boolean stale;

    /**
     * Creates the method group.
     *
     * @param client The client.
     * @param heads The newest head seen of each collection, shared with the session file.
     */
    public SyncMethods(SocialboxClient client, Map<String, Long> heads)
    {
        super(client);
        this.lock = new Object();
        this.records = new HashMap<>();
        this.tombstones = new HashMap<>();
        this.stale = true;
        this.heads = heads;
    }

    /**
     * Applies sealed writes atomically.
     *
     * @param writes The writes.
     * @return The changes.
     * @throws SocialboxException With SYNC_CONFLICT if a record changed since it was read.
     */
    public List<SyncChange> put(List<SyncWrite> writes)
    {
        return this.call(StandardMethod.SYNC_PUT, parameters("writes", writes), new TypeReference<>() {});
    }

    /**
     * Returns records as the server stores them.
     *
     * @param recordIds The identifiers.
     * @return The records.
     */
    public List<SyncRecord> get(List<byte[]> recordIds)
    {
        return this.call(StandardMethod.SYNC_GET, parameters("record_ids", recordIds), new TypeReference<>() {});
    }

    /**
     * Lists records changed after a cursor, as the server stores them.
     *
     * @param after The cursor.
     * @param limit The page size, null for the server's default.
     * @return The page.
     */
    public CursorPage<SyncRecord> list(long after, Integer limit)
    {
        return this.call(StandardMethod.SYNC_LIST, parameters("after", after, "limit", limit), new TypeReference<>() {});
    }

    // The local copy

    /**
     * Catches up with the server and verifies every collection; then the relationship lists are checked from their
     * pinned heads when due ({@link ContactsMethods#onSynced(byte[], byte[])}).
     *
     * @throws SocialboxException If the server's store does not match what the sessions wrote.
     */
    public void pull()
    {
        synchronized(this.lock)
        {
            KeyRing ring = this.client.requireKeyRing();
            PeerAddress address = this.client.requireOrigin();
            byte[] indexKey = ring.indexKey();
            while(true)
            {
                CursorPage<SyncRecord> page = this.list(this.cursor, null);
                if(page.reset())
                {
                    this.records.clear();
                    this.tombstones.clear();
                    this.cursor = 0;
                    continue;
                }

                for(SyncRecord record : page.items())
                {
                    this.apply(record, ring, address, indexKey);
                }

                this.cursor = page.cursor();
                if(!page.more())
                {
                    break;
                }
            }

            this.verify(indexKey);
            this.pulled = System.currentTimeMillis();
            this.stale = false;
            // The relationship lists are checked from their pinned heads, in the background when due; the pins are read
            // from the copy just verified, without another round trip
            this.client.contacts().onSynced(this.peek(indexKey, ContactsMethods.RELATIONSHIPS, ContactsMethods.PIN_BLOCKS),
                    this.peek(indexKey, ContactsMethods.RELATIONSHIPS, ContactsMethods.PIN_REVOCATIONS));
            // The transparency heads the account's devices shared, likewise read from the copy so checks never call out
            Map<String, byte[]> heads = new HashMap<>();
            this.records.values().stream().filter(cached -> cached.entry().collection().equals(TransparencyMethods.HEADS) && !cached.entry().isHead())
                    .forEach(cached -> heads.put(cached.entry().name(), cached.entry().value()));
            this.client.transparency().onSynced(heads);
            this.keep();
        }
    }

    /**
     * The account's sync store as this device holds it, so no server holds the only copy (core section 5.9).
     *
     * @param collections Every live record's value, by collection and name.
     * @param heads The head counter of each collection.
     */
    public record Replica(Map<String, Map<String, byte[]>> collections, Map<String, Long> heads)
    {
    }

    /**
     * Returns the sync store as this device last pulled it.
     *
     * @return The replica.
     */
    public Replica replica()
    {
        synchronized(this.lock)
        {
            Map<String, Map<String, byte[]>> collections = new HashMap<>();
            Map<String, Long> heads = new HashMap<>();
            for(Cached cached : this.records.values())
            {
                if(cached.entry().isHead())
                {
                    heads.put(cached.entry().collection(), Head.decode(cached.entry().value()).head());
                }
                else
                {
                    collections.computeIfAbsent(cached.entry().collection(), key -> new HashMap<>()).put(cached.entry().name(), cached.entry().value().clone());
                }
            }

            return new Replica(collections, heads);
        }
    }

    /**
     * Returns the replica this device saved in its local history, for when the server is gone.
     *
     * @return The replica, null if none was saved or no history is open.
     * @throws IOException If the saved replica cannot be read.
     */
    public Replica loadReplica() throws IOException
    {
        LocalHistory history = this.client.getHistory();
        return history == null || !history.isUnlocked() ? null : history.loadState(REPLICA, Replica.class);
    }

    /**
     * Saves the replica beside the local history, when one is open.
     */
    private void keep()
    {
        LocalHistory history = this.client.getHistory();
        if(history == null || !history.isUnlocked())
        {
            return;
        }

        try
        {
            // shortcut: the whole store is written again after each pull that ran; write only changed collections if it grows large
            history.saveState(REPLICA, this.replica());
        }
        catch(IOException e)
        {
            // The server still holds the store; the next pull tries again
        }
    }

    /**
     * Writes a replica into the empty store of a server the account moved to. Every record is written
     * at revision 1, and each collection's head counter continues from the replica's, so the pins of the account's
     * other devices still check.
     *
     * @param replica The replica.
     * @throws SocialboxException With SYNC_CONFLICT if the store is not empty.
     */
    public void restore(Replica replica)
    {
        synchronized(this.lock)
        {
            KeyRing ring = this.client.requireKeyRing();
            PeerAddress origin = this.client.requireOrigin();
            byte[] indexKey = ring.indexKey();
            long generation = ring.getGeneration();
            byte[] syncKey = ring.syncKey(generation);
            for(Map.Entry<String, Map<String, byte[]>> collection : replica.collections().entrySet())
            {
                byte[] digest = new byte[32];
                List<SyncWrite> writes = new ArrayList<>();
                for(Map.Entry<String, byte[]> record : collection.getValue().entrySet())
                {
                    byte[] recordId = SyncCryptography.recordId(indexKey, collection.getKey(), record.getKey());
                    digest = SyncCryptography.digestAdd(digest, SyncCryptography.digestTerm(indexKey, recordId, 1));
                    writes.add(new SyncWrite(recordId, 0, generation, SyncCryptography.sealRecord(syncKey, origin, recordId, 1, generation,
                            new SyncEntry(collection.getKey(), record.getKey(), record.getValue()))));
                    if(writes.size() == RESTORE_BATCH)
                    {
                        this.put(writes);
                        writes = new ArrayList<>();
                    }
                }

                // The head goes last, so the collection checks only once all of it is in
                long counter = replica.heads().getOrDefault(collection.getKey(), 0L) + 1;
                byte[] headId = SyncCryptography.recordId(indexKey, collection.getKey(), "");
                Head head = new Head(counter, collection.getValue().size(), digest);
                writes.add(new SyncWrite(headId, 0, generation, SyncCryptography.sealRecord(syncKey, origin, headId, 1, generation,
                        new SyncEntry(collection.getKey(), "", head.encode()))));
                this.put(writes);
            }

            this.records.clear();
            this.tombstones.clear();
            this.cursor = 0;
            this.stale = true;
        }

        this.pull();
    }

    /**
     * Retrieves a copy of the value associated with the specified record, if it exists,
     * based on the provided index key, collection, and name. The method accesses in-memory
     * cached records for optimized retrieval.
     *
     * @param indexKey A byte array representing the cryptographic key used to compute the record identifier for retrieval.
     * @param collection The name of the collection that contains the record.
     * @param name The name of the record within the collection.
     * @return A copy of the record's value as a byte array, or null if the record is not found.
     */
    private byte[] peek(byte[] indexKey, String collection, String name)
    {
        Cached cached = this.records.get(HEX.formatHex(SyncCryptography.recordId(indexKey, collection, name)));
        return cached == null ? null : cached.entry().value().clone();
    }

    /**
     * Processes a synchronization record by applying it to the internal cache, resolving deletions,
     * validating integrity, and handling cryptographic operations.
     *
     * @param record The synchronization record to be applied. Contains the data, metadata, and revision info.
     * @param ring The key ring used to retrieve cryptographic keys for decryption and validation.
     * @param address The account's origin, which sync records bind (section 5.9).
     * @param indexKey A byte array representing the cryptographic index key used for integrity verification.
     * @throws VerificationException If the record fails integrity checks, decryption, or any verification process.
     */
    private void apply(SyncRecord record, KeyRing ring, PeerAddress address, byte[] indexKey)
    {
        String key = HEX.formatHex(record.recordId());
        if(record.isDeleted())
        {
            // A name written again must replace the tombstone's revision, or the server reports a conflict
            this.records.remove(key);
            this.tombstones.put(key, record.revision());
            return;
        }

        this.tombstones.remove(key);

        SyncEntry entry;
        try
        {
            entry = SyncCryptography.openRecord(ring.syncKey(record.generation()), address, record.recordId(), record.revision(), record.generation(),
                    record.value());
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, "A sync record does not open: " + e.getMessage());
        }

        if(!Arrays.equals(record.recordId(), SyncCryptography.recordId(indexKey, entry.collection(), entry.name())))
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, "A sync record is stored under another record's identifier");
        }

        this.records.put(key, new Cached(record, entry));
    }

    /**
     * Marks the local copy out of date, so the next read catches up with the server (called when a
     * {@code sync} update stream moves).
     */
    public void invalidate()
    {
        this.stale = true;
    }

    /**
     * Catches up when the local copy may be out of date, which is after {@link #invalidate()} or when it was last
     * brought up to date more than a moment ago. Reads therefore cost no round trip when nothing changed, while writes
     * still name the revisions they replace and retry on a conflict.
     */
    private void refresh()
    {
        if(this.stale || System.currentTimeMillis() - this.pulled > FRESHNESS)
        {
            this.pull();
        }
    }

    /**
     * Returns a record's value.
     *
     * @param collection The collection.
     * @param name The name.
     * @return The value, null if there is no such record.
     */
    public byte[] get(String collection, String name)
    {
        requireName(name);
        synchronized(this.lock)
        {
            this.refresh();
            Cached cached = this.records.get(HEX.formatHex(SyncCryptography.recordId(this.client.requireKeyRing().indexKey(), collection, name)));
            return cached == null ? null : cached.entry().value().clone();
        }
    }

    /**
     * Returns every record of a collection.
     *
     * @param collection The collection.
     * @return The values by name.
     */
    public Map<String, byte[]> getAll(String collection)
    {
        synchronized(this.lock)
        {
            this.refresh();
            Map<String, byte[]> values = new LinkedHashMap<>();
            this.records.values().stream().filter(cached -> cached.entry().collection().equals(collection) && !cached.entry().isHead())
                    .sorted((a, b) -> a.entry().name().compareTo(b.entry().name()))
                    .forEach(cached -> values.put(cached.entry().name(), cached.entry().value().clone()));
            return values;
        }
    }

    /**
     * Returns the names of a collection's records.
     *
     * @param collection The collection.
     * @return The names, sorted.
     */
    public List<String> list(String collection)
    {
        return List.copyOf(this.getAll(collection).keySet());
    }

    /**
     * Writes a record, sealed under the newest generation, and its collection's head in one atomic call.
     *
     * @param collection The collection.
     * @param name The name.
     * @param value The value.
     */
    public void put(String collection, String name, byte[] value)
    {
        Objects.requireNonNull(value);
        this.write(collection, name, current -> value);
    }

    /**
     * Changes a record from its current value, the way to change what another device may change at the same time
     * (refetch, merge and retry, section 13.3). The change runs on the current value and again on the newer one each
     * time another session wrote the record first, so no device's change is lost; a change that returns null deletes
     * the record.
     *
     * @param collection The collection.
     * @param name The name.
     * @param change Computes the new value from the current one (null if there is none); it may run several times.
     * @return The value written, null if the record was deleted or left absent.
     */
    public byte[] update(String collection, String name, UnaryOperator<byte[]> change)
    {
        Objects.requireNonNull(change);
        byte[][] written = new byte[1][];
        this.write(collection, name, current ->
        {
            written[0] = change.apply(current);
            return written[0];
        });
        return written[0];
    }

    /**
     * Deletes a record and updates its collection's head in one atomic call.
     *
     * @param collection The collection.
     * @param name The name.
     * @return True if the record existed.
     */
    public boolean delete(String collection, String name)
    {
        return this.write(collection, name, current -> null);
    }

    /**
     * Writes or deletes a record and its head, retrying when another session changed them in between. Each attempt
     * computes the value from the record as it is then, and waits a little longer (with jitter) than the last.
     */
    private boolean write(String collection, String name, UnaryOperator<byte[]> next)
    {
        requireName(name);
        synchronized(this.lock)
        {
            boolean behind = false;
            for(int attempt = 1; ; attempt++)
            {
                if(attempt == 1)
                {
                    this.refresh();
                }
                else if(behind)
                {
                    this.pull();
                }

                KeyRing ring = this.client.requireKeyRing();
                PeerAddress address = this.client.requireOrigin();
                byte[] indexKey = ring.indexKey();
                long generation = ring.getGeneration();
                byte[] recordId = SyncCryptography.recordId(indexKey, collection, name);
                byte[] headId = SyncCryptography.recordId(indexKey, collection, "");
                Cached existing = this.records.get(HEX.formatHex(recordId));
                Cached headRecord = this.records.get(HEX.formatHex(headId));
                byte[] value = next.apply(existing == null ? null : existing.entry().value());
                if(value == null && existing == null)
                {
                    return false;
                }

                Head head = headRecord == null ? new Head(0, 0, new byte[32]) : Head.decode(headRecord.entry().value());
                long expected = existing != null ? existing.record().revision() : this.tombstones.getOrDefault(HEX.formatHex(recordId), 0L);
                long revision = expected + 1;
                byte[] digest = head.digest();
                long count = head.count();
                if(existing != null)
                {
                    digest = SyncCryptography.digestSubtract(digest, SyncCryptography.digestTerm(indexKey, recordId, expected));
                    count--;
                }

                if(value != null)
                {
                    digest = SyncCryptography.digestAdd(digest, SyncCryptography.digestTerm(indexKey, recordId, revision));
                    count++;
                }

                Head newHead = new Head(head.head() + 1, count, digest);
                long headExpected = headRecord == null ? 0 : headRecord.record().revision();
                SyncEntry recordEntry = new SyncEntry(collection, name, value == null ? new byte[0] : value);
                SyncEntry headEntry = new SyncEntry(collection, "", newHead.encode());
                byte[] sealedRecord = value == null ? null : SyncCryptography.sealRecord(ring.syncKey(generation), address, recordId, revision, generation,
                        recordEntry);
                byte[] sealedHead = SyncCryptography.sealRecord(ring.syncKey(generation), address, headId, headExpected + 1, generation, headEntry);
                List<SyncWrite> writes = List.of(new SyncWrite(recordId, expected, generation, sealedRecord),
                        new SyncWrite(headId, headExpected, generation, sealedHead));
                List<SyncChange> changes;
                try
                {
                    changes = this.put(writes);
                }
                catch(SocialboxException e)
                {
                    if(e.getError() == StandardError.SYNC_CONFLICT && attempt < MAX_ATTEMPTS)
                    {
                        // Rebase on what the server holds (data.current). A tombstone it purged meanwhile is forgotten
                        // here too, without a round trip; anything newer is read before trying again
                        behind = this.rebase(e.getData("current"));
                        if(attempt > 1 || behind)
                        {
                            // Many devices writing one collection all move its head, so spread the retries out, a
                            // little longer each time
                            try
                            {
                                Thread.sleep((long) (Math.min(2_000L, 20L << Math.min(7, attempt - 1)) * ThreadLocalRandom.current().nextDouble()));
                            }
                            catch(InterruptedException interrupted)
                            {
                                Thread.currentThread().interrupt();
                                throw e;
                            }
                        }

                        continue;
                    }

                    throw e;
                }

                // The local copy follows at once; the cursor stays, so the next pull sees these changes again harmlessly
                if(value == null)
                {
                    this.records.remove(HEX.formatHex(recordId));
                    this.tombstones.put(HEX.formatHex(recordId), revision);
                }
                else
                {
                    this.tombstones.remove(HEX.formatHex(recordId));
                    this.records.put(HEX.formatHex(recordId), new Cached(new SyncRecord(recordId, revision, generation, sealedRecord, changes.getFirst().modseq()), recordEntry));
                }

                this.records.put(HEX.formatHex(headId), new Cached(new SyncRecord(headId, headExpected + 1, generation, sealedHead, changes.getLast().modseq()), headEntry));
                this.heads.put(collection, newHead.head());
                return true;
            }
        }
    }

    /**
     * Applies a {@code SYNC_CONFLICT}'s current revisions to the local copy. For a name this copy holds no live value
     * of, the server's word is taken directly. Revision 0 means it no longer has the name (its tombstone was purged),
     * so the tombstone is forgotten and the name written as new; any other revision is read by identifier. A live
     * record (or head) at another revision means another session wrote first, so the copy catches up.
     *
     * @param current The revisions by hexadecimal record identifier, as the error's data names them.
     * @return Whether the local copy is behind and must catch up before trying again.
     */
    private boolean rebase(Object current)
    {
        if(!(current instanceof Map<?, ?> revisions) || revisions.isEmpty())
        {
            return true;
        }

        boolean behind = false;
        List<byte[]> unknown = new ArrayList<>();
        for(Map.Entry<?, ?> entry : revisions.entrySet())
        {
            String key = String.valueOf(entry.getKey()).toLowerCase(Locale.ROOT);
            long revision = entry.getValue() instanceof Number number ? number.longValue() : -1;
            Cached cached = this.records.get(key);
            if(cached != null)
            {
                behind |= revision != cached.record().revision();
            }
            else if(revision == 0)
            {
                this.tombstones.remove(key);
            }
            else if(revision != this.tombstones.getOrDefault(key, 0L))
            {
                try
                {
                    unknown.add(HEX.parseHex(key));
                }
                catch(IllegalArgumentException e)
                {
                    behind = true;
                }
            }
        }

        if(!unknown.isEmpty())
        {
            KeyRing ring = this.client.requireKeyRing();
            PeerAddress address = this.client.requireOrigin();
            byte[] indexKey = ring.indexKey();
            for(SyncRecord record : this.get(unknown))
            {
                this.apply(record, ring, address, indexKey);
            }
        }

        return behind;
    }

    /**
     * Verifies the consistency and integrity of the collections by analyzing
     * the records and their corresponding collection heads. During verification,
     * it ensures that each collection with records has a defined head,
     * validates the collection head against its members, and checks for
     * rollback conditions against previously seen heads.
     *
     * @param indexKey A byte array serving as the cryptographic key used to compute the digests for record validation
     *                 during the verification process.
     * @throws VerificationException If a verification issue arises, such as a collection missing its head, records not
     *                               matching their head, or a collection being rolled back.
     */
    private void verify(byte[] indexKey)
    {
        Map<String, Head> collectionHeads = new HashMap<>();
        Map<String, List<Cached>> collections = new HashMap<>();
        for(Cached cached : this.records.values())
        {
            if(cached.entry().isHead())
            {
                collectionHeads.put(cached.entry().collection(), Head.decode(cached.entry().value()));
            }
            else
            {
                collections.computeIfAbsent(cached.entry().collection(), key -> new ArrayList<>()).add(cached);
            }
        }

        for(String collection : collections.keySet())
        {
            if(!collectionHeads.containsKey(collection))
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, String.format("The collection %s has records but no head", collection));
            }
        }

        for(Map.Entry<String, Head> entry : collectionHeads.entrySet())
        {
            byte[] digest = new byte[32];
            List<Cached> members = collections.getOrDefault(entry.getKey(), List.of());
            for(Cached cached : members)
            {
                digest = SyncCryptography.digestAdd(digest, SyncCryptography.digestTerm(indexKey, cached.record().recordId(), cached.record().revision()));
            }

            if(members.size() != entry.getValue().count() || !Arrays.equals(digest, entry.getValue().digest()))
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, String.format("The collection %s does not match its head: records were dropped, replayed or injected",
                        entry.getKey()));
            }
        }

        for(Map.Entry<String, Long> seen : this.heads.entrySet())
        {
            Head current = collectionHeads.get(seen.getKey());
            if(current == null || current.head() < seen.getValue())
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, String.format("The collection %s was rolled back", seen.getKey()));
            }
        }

        collectionHeads.forEach((collection, head) -> this.heads.put(collection, head.head()));
        this.verified = collectionHeads.entrySet().stream().filter(entry -> !entry.getKey().equals(SESSIONS)).map(entry -> new Heartbeat.CollectionHead(
                entry.getKey(), entry.getValue().head(), entry.getValue().digest())).toList();
    }

    /**
     * Returns the heads of the collections as this session last verified them, for its heartbeat (core section 13.2).
     *
     * @return The heads, without the heartbeats' own collection.
     */
    public List<Heartbeat.CollectionHead> verifiedHeads()
    {
        return this.verified;
    }

    private static void requireName(String name)
    {
        if(name == null || name.isEmpty())
        {
            throw new IllegalArgumentException("Record names are not empty");
        }
    }

    /**
     * Encapsulates a cached entry for synchronization methods. This record serves as an in-memory representation
     * combining a synchronization record and its corresponding synchronization entry. It supports the synchronization
     * mechanism by storing pre-fetched or processed data, optimizing performance by avoiding redundant computations
     * or lookups during the sync process.
     *
     * @param record The synchronization record, representing the server's view of an account's sync store.
     * @param entry  The synchronization entry, representing additional metadata or state associated with the record.
     */
    private record Cached(SyncRecord record, SyncEntry entry)
    {
    }

    /**
     * Represents the head of a collection, storing metadata such as the collection's unique identifier,
     * the revision count, and a cryptographic digest.
     */
    private record Head(long head, long count, byte[] digest)
    {
        private byte[] encode()
        {
            return new LpWriter().integer(this.head).integer(this.count).lp(this.digest).toByteArray();
        }

        private static Head decode(byte[] value)
        {
            try
            {
                LpReader reader = new LpReader(value);
                Head head = new Head(reader.integer(), reader.integer(), reader.lp());
                if(reader.hasRemaining() || head.digest().length != Cryptography.HASH_LENGTH || head.count() < 0)
                {
                    throw new VerificationException(VerificationException.Reason.INTEGRITY, "Malformed collection head");
                }

                return head;
            }
            catch(IllegalArgumentException e)
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, "Malformed collection head");
            }
        }
    }
}
