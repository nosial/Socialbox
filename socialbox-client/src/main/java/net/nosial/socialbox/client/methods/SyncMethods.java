package net.nosial.socialbox.client.methods;

import java.util.HashSet;
import net.nosial.socialbox.objects.accounts.AccountState;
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
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;


public final class SyncMethods extends AbstractMethods
{
    public static final String SESSIONS = FunctionSet.CORE.collection("sessions");
    public static final String SETTINGS = FunctionSet.CORE.collection("settings");
    public static final String HOST_KEYS = FunctionSet.CORE.collection("host_keys");
    public static final String KEYS = FunctionSet.CORE.collection("keys");
    private static final Set<String> KEPT = Set.of(KEYS, ChatsMethods.DIRECT, ChatsMethods.HANDOFF, ChatsMethods.DRAFTS, LocalHistory.HANDOFF, InboxMethods.DRAFTS);
    private static final long KEEP_REPLACED = 30L * 24 * 60 * 60 * 1000;
    private static final long KEEP_VAULTS = 24L * 60 * 60 * 1000;
    private static final int MAX_DRAFT_SEALS = 3;
    private static final int MAX_ATTEMPTS = 24;
    private static final int RESTORE_BATCH = 64;
    private static final String REPLICA = "sync-replica";
    private static final long FRESHNESS = 2_000;
    private static final HexFormat HEX = HexFormat.of();

    private final Object lock;
    private final Map<String, Cached> records;
    private final Map<String, Long> heads;
    private volatile Map<String, Long> expected = Map.of();
    private volatile List<Heartbeat.CollectionHead> verified = List.of();
    private final Map<String, Long> tombstones;
    private long cursor;
    private volatile long pulled;
    private volatile boolean stale;
    private boolean trusted;
    private boolean kept;
    private volatile long updated;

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
            boolean fresh = this.kept;
            long after = this.kept ? 0 : this.cursor;
            List<SyncRecord> changes = new ArrayList<>();
            while(true)
            {
                CursorPage<SyncRecord> page = this.list(after, null);
                if(page.reset())
                {
                    changes.clear();
                    fresh = true;
                    after = 0;
                    continue;
                }

                changes.addAll(page.items());
                after = page.cursor();
                if(!page.more())
                {
                    break;
                }
            }

            this.trusted = false;
            this.kept = false;
            if(fresh)
            {
                this.records.clear();
                this.tombstones.clear();
            }

            for(SyncRecord record : changes)
            {
                this.apply(record, ring, address, indexKey);
            }

            this.cursor = after;
            this.verify(indexKey);
            if(this.pulled == 0)
            {
                this.client.checkFirstPull(this.records.values().stream().map(Cached::entry).filter(entry -> !entry.isHead() &&
                        entry.collection().equals(SESSIONS)).map(SyncEntry::value).toList());
            }

            this.pulled = System.currentTimeMillis();
            this.updated = this.pulled;
            this.trusted = true;
            this.stale = false;
            this.client.contacts().onSynced(this.peek(indexKey, ContactsMethods.RELATIONSHIPS, ContactsMethods.PIN_BLOCKS),
                    this.peek(indexKey, ContactsMethods.RELATIONSHIPS, ContactsMethods.PIN_REVOCATIONS));
            Map<String, byte[]> accepted = new HashMap<>();
            this.records.values().stream().filter(cached -> cached.entry().collection().equals(HOST_KEYS) && !cached.entry().isHead())
                    .forEach(cached -> accepted.put(cached.entry().name(), cached.entry().value()));
            this.client.onAcceptedHostKeys(accepted);
            Map<String, byte[]> heads = new HashMap<>();
            this.records.values().stream().filter(cached -> cached.entry().collection().equals(TransparencyMethods.HEADS) && !cached.entry().isHead())
                    .forEach(cached -> heads.put(cached.entry().name(), cached.entry().value()));
            this.client.transparency().onSynced(heads);
            this.client.files().onSynced(this.heads.get(FilesMethods.ENTRIES));
            this.keep();
        }
    }

    /**
     * The account's sync store as this device holds it, so no server holds the only copy.
     *
     * @param collections Every live record's value, by collection and name.
     * @param heads The head counter of each collection.
     * @param updated When this device last brought it up to date (ms).
     */
    public record Replica(Map<String, Map<String, byte[]>> collections, Map<String, Long> heads, long updated)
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

            return new Replica(collections, heads, this.updated);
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
     * Answers reads from the replica saved on this device until the server can be reached. Writes wait for the server.
     *
     * @return False if none was saved.
     */
    private boolean load()
    {
        Replica replica;
        try
        {
            replica = this.loadReplica();
        }
        catch(IOException e)
        {
            return false;
        }

        if(replica == null)
        {
            return false;
        }

        KeyRing ring = this.client.readingKeyRing();
        this.records.clear();
        this.tombstones.clear();
        this.cursor = 0;
        replica.collections().forEach((collection, records) -> records.forEach((name, value) -> this.hold(ring, new SyncEntry(collection, name, value))));
        replica.heads().forEach((collection, head) ->
        {
            this.hold(ring, new SyncEntry(collection, "", new Head(head, 0, new byte[Cryptography.HASH_LENGTH]).encode()));
            this.heads.merge(collection, head, Math::max);
        });
        this.updated = replica.updated();
        this.kept = true;
        this.trusted = true;
        return true;
    }

    /**
     * Associates a given sync entry with a key ring by creating and storing a cached sync record.
     *
     * @param ring  the key ring containing the encryption keys and generation information
     * @param entry the sync entry to be held with associated metadata
     */
    private void hold(KeyRing ring, SyncEntry entry)
    {
        byte[] recordId = SyncCryptography.recordId(ring.indexKey(), entry.collection(), entry.name());
        this.records.put(HEX.formatHex(recordId), new Cached(new SyncRecord(recordId, 0, ring.getGeneration(), new byte[0], 0), entry));
    }

    /**
     * Returns when the copy that reads are answered from was last brought up to date, so an application can say how old
     * it is while the server cannot be reached.
     *
     * @return The time (ms), 0 if there is no copy yet.
     */
    public long getUpdated()
    {
        return this.updated;
    }

    /**
     * Saves what this device wrote since the last pull too, before its history closes.
     */
    public void keepWritten()
    {
        synchronized(this.lock)
        {
            if(this.trusted && !this.kept)
            {
                this.keep();
            }
        }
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
            Map<String, Map<String, byte[]>> collections = new HashMap<>(replica.collections());
            replica.heads().keySet().forEach(name -> collections.putIfAbsent(name, Map.of()));
            for(Map.Entry<String, Map<String, byte[]>> collection : collections.entrySet())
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
            this.kept = false;
            this.trusted = false;
            this.stale = true;
        }

        this.pull();
    }

    /**
     * Repairs the store after a recovery. What a thief sealed under a generation the recovery ended opens for nobody, and one
     * such record stops the whole store. A record that opens stays. Any other becomes this device's copy again, or is deleted
     * when it has none. What this device holds and the server lost is written again. Each collection's head counts past
     * every one known, so the pins of the account's other devices still check.
     *
     * @param replica What this device held before the recovery, null if nothing.
     */
    public void repair(Replica replica)
    {
        Replica held = replica == null ? new Replica(Map.of(), Map.of(), 0) : replica;
        synchronized(this.lock)
        {
            for(int attempt = 1; ; attempt++)
            {
                try
                {
                    this.rewrite(held);
                    break;
                }
                catch(SocialboxException e)
                {
                    // Another device wrote meanwhile
                    if(e.getError() != StandardError.SYNC_CONFLICT || attempt >= MAX_ATTEMPTS)
                    {
                        throw e;
                    }
                }
            }

            this.records.clear();
            this.tombstones.clear();
            this.cursor = 0;
            this.kept = false;
            this.trusted = false;
            this.stale = true;
        }

        this.pull();
    }

    /**
     * Rewrites the internal records and collections using the provided {@link Replica} and synchronizes them based on
     * the client's key ring, origin, and the persistence state of stored records.
     *
     * @param held the {@link Replica} object containing collections and records that need to be rewritten
     *             to align with the client's current synchronization state.
     */
    private void rewrite(Replica held)
    {
        KeyRing ring = this.client.requireKeyRing();
        PeerAddress origin = this.client.requireOrigin();
        byte[] indexKey = ring.indexKey();
        long generation = ring.getGeneration();
        byte[] syncKey = ring.syncKey(generation);
        Map<String, SyncRecord> stored = this.listAll();
        Map<String, Long> counters = new HashMap<>(this.heads);
        held.heads().forEach((collection, head) -> counters.merge(collection, head, Math::max));
        Map<String, Map<String, Long>> members = new HashMap<>();
        Set<String> intact = new HashSet<>();
        stored.forEach((key, record) ->
        {
            if(record.isDeleted())
            {
                return;
            }

            try
            {
                SyncEntry entry = open(record, ring, origin, indexKey);
                intact.add(key);
                if(entry.isHead())
                {
                    counters.merge(entry.collection(), Head.decode(entry.value()).head(), Math::max);
                }
                else
                {
                    members.computeIfAbsent(entry.collection(), collection -> new HashMap<>()).put(key, record.revision());
                }
            }
            catch(VerificationException e)
            {
                // Replaced or deleted below
            }
        });

        List<SyncWrite> writes = new ArrayList<>();
        Set<String> kept = new HashSet<>(intact);
        held.collections().forEach((collection, records) -> records.forEach((name, value) ->
        {
            byte[] recordId = SyncCryptography.recordId(indexKey, collection, name);
            String key = HEX.formatHex(recordId);
            if(kept.add(key))
            {
                long expected = stored.containsKey(key) ? stored.get(key).revision() : 0;
                writes.add(new SyncWrite(recordId, expected, generation, SyncCryptography.sealRecord(syncKey, origin, recordId, expected + 1, generation,
                        new SyncEntry(collection, name, value))));
                members.computeIfAbsent(collection, ignored -> new HashMap<>()).put(key, expected + 1);
            }
        }));
        Set<String> collections = new HashSet<>(members.keySet());
        collections.addAll(counters.keySet());
        List<SyncWrite> headWrites = new ArrayList<>();
        for(String collection : collections)
        {
            byte[] digest = new byte[Cryptography.HASH_LENGTH];
            Map<String, Long> records = members.getOrDefault(collection, Map.of());
            for(Map.Entry<String, Long> record : records.entrySet())
            {
                digest = SyncCryptography.digestAdd(digest, SyncCryptography.digestTerm(indexKey, HEX.parseHex(record.getKey()), record.getValue()));
            }

            byte[] headId = SyncCryptography.recordId(indexKey, collection, "");
            String key = HEX.formatHex(headId);
            kept.add(key);
            long expected = stored.containsKey(key) ? stored.get(key).revision() : 0;
            // A head written once per revision counts at least as far, which matters when no readable one is left
            long counter = Math.max(counters.getOrDefault(collection, 0L), expected) + 1;
            headWrites.add(new SyncWrite(headId, expected, generation, SyncCryptography.sealRecord(syncKey, origin, headId, expected + 1, generation,
                    new SyncEntry(collection, "", new Head(counter, records.size(), digest).encode()))));
        }

        stored.forEach((key, record) ->
        {
            if(!record.isDeleted() && !kept.contains(key))
            {
                writes.add(new SyncWrite(record.recordId(), record.revision(), generation, null));
            }
        });
        // The heads go last, so a collection checks only once all of it is in
        writes.addAll(headWrites);
        for(int from = 0; from < writes.size(); from += RESTORE_BATCH)
        {
            this.put(writes.subList(from, Math.min(writes.size(), from + RESTORE_BATCH)));
        }
    }

    /**
     * Retrieves all synchronization records from a data source and stores them in a map.
     * The method iterates through paginated results, fetching and aggregating records
     * until all pages have been processed.
     *
     * @return a map containing all synchronization records, where the key is a formatted
     *         hexadecimal string of the record ID and the value is the corresponding SyncRecord object.
     */
    private Map<String, SyncRecord> listAll()
    {
        Map<String, SyncRecord> stored = new HashMap<>();
        long after = 0;
        while(true)
        {
            CursorPage<SyncRecord> page = this.list(after, null);
            if(page.reset())
            {
                stored.clear();
                after = 0;
                continue;
            }

            page.items().forEach(record -> stored.put(HEX.formatHex(record.recordId()), record));
            after = page.cursor();
            if(!page.more())
            {
                return stored;
            }
        }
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
     * @param address The account's origin, which sync records bind.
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
        this.records.put(key, new Cached(record, open(record, ring, address, indexKey)));
    }

    /**
     * Opens a synchronization record with the provided parameters, verifies its integrity,
     * and returns the corresponding SyncEntry object.
     *
     * @param record the synchronization record to be opened
     * @param ring the key ring containing the necessary cryptographic keys
     * @param address the peer address associated with the record
     * @param indexKey the index key for computing record identifiers
     * @return the SyncEntry object representing the opened synchronization record
     * @throws VerificationException if the integrity check fails or the record cannot be opened
     */
    private static SyncEntry open(SyncRecord record, KeyRing ring, PeerAddress address, byte[] indexKey)
    {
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

        return entry;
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
     * still name the revisions they replace and retry on a conflict. While the server cannot be reached, reads are answered from
     * the last copy that passed every check. A store that fails a check is an error, never a reason to show an older copy.
     */
    private void refresh()
    {
        if(this.stale || System.currentTimeMillis() - this.pulled > FRESHNESS)
        {
            this.client.readOr(() ->
            {
                this.pull();
                return true;
            }, () -> this.trusted || this.load() ? true : null);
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
            KeyRing ring = this.client.readingKeyRing();
            Cached cached = this.records.get(HEX.formatHex(SyncCryptography.recordId(ring.indexKey(), collection, name)));
            Opened opened = cached == null ? null : this.open(ring, cached.entry());
            return opened == null ? null : opened.value();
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
            KeyRing ring = this.client.readingKeyRing();
            Map<String, byte[]> values = new LinkedHashMap<>();
            this.records.values().stream().filter(cached -> cached.entry().collection().equals(collection) && !cached.entry().isHead())
                    .sorted((a, b) -> a.entry().name().compareTo(b.entry().name()))
                    .forEach(cached ->
                    {
                        Opened opened = this.open(ring, cached.entry());
                        if(opened != null)
                        {
                            values.put(cached.entry().name(), opened.value());
                        }
                    });
            return values;
        }
    }

    /**
     * Returns a collection's head, which moves with every change to the collection, so callers can keep what they decoded
     * from it until it moves.
     *
     * @param collection The collection.
     * @return The head, -1 if the collection was never written.
     */
    public long head(String collection)
    {
        synchronized(this.lock)
        {
            this.refresh();
            Long head = this.heads.get(collection);
            return head == null ? -1 : head;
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
     *The change runs on the current value and again on the newer one each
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
                    if(this.kept)
                    {
                        this.pull();
                    }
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
                Opened opened = existing == null ? null : this.open(ring, existing.entry());
                byte[] value = next.apply(opened == null ? null : opened.value());
                if(value == null && existing == null)
                {
                    return false;
                }

                if(value != null && opened != null && Arrays.equals(value, opened.value()) && opened.generation() == generation)
                {
                    // Nothing changed, so the collection's head, which every device writes, is left alone
                    return true;
                }

                byte[] stored = value == null ? new byte[0] : this.seal(ring, collection, name, value);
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
                SyncEntry recordEntry = new SyncEntry(collection, name, stored);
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
                        behind = this.rebase(e.getData("current"));
                        if(attempt > 1 || behind)
                        {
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
     * A value as callers see it.
     *
     * @param value The value.
     * @param generation The newest generation it opened under, the ring's own for a collection without a second seal.
     */
    private record Opened(byte[] value, long generation)
    {
    }

    /**
     * Opens an entry's value.
     *
     * @return The value, null if it has a second seal this device holds no key for.
     */
    private Opened open(KeyRing ring, SyncEntry entry)
    {
        if(!KEPT.contains(entry.collection()))
        {
            return new Opened(entry.value().clone(), ring.getGeneration());
        }

        Opened newest = null;
        for(SyncCryptography.KeptSeal seal : SyncCryptography.decodeKept(entry.value()))
        {
            byte[] keepKey = newest != null && seal.generation() <= newest.generation() ? null : ring.keepKey(seal.generation());
            if(keepKey == null)
            {
                continue;
            }

            try
            {
                newest = new Opened(SyncCryptography.openKept(keepKey, this.client.requireOrigin(), entry.collection(), entry.name(), seal), seal.generation());
            }
            catch(CryptographyException e)
            {
                // Sealed for a generation another device prepared and never started
            }
        }

        return newest;
    }

    /**
     * Encrypts and seals a byte array value using the provided KeyRing. This method ensures
     * secure encoding for retained data associated with a specific collection and name.
     *
     * @param ring The KeyRing instance containing cryptographic keys and generation information.
     * @param collection The name of the collection that the value belongs to. Encryption is applied
     *                   only if the collection is part of the retained set.
     * @param name The name of the specific data item within the collection that needs to be sealed.
     * @param value The byte array value to be encrypted and sealed.
     * @return A byte array representing the sealed and encrypted value. If the collection is not part of the retained
     *         set, the original byte array value is returned.
     * @throws CryptographyException If the required vault secret of the current generation is unavailable.
     */
    private byte[] seal(KeyRing ring, String collection, String name, byte[] value)
    {
        if(!KEPT.contains(collection))
        {
            return value;
        }

        long generation = ring.getGeneration();
        if(!ring.hasVault(generation))
        {
            throw new CryptographyException(String.format("This session does not hold the vault secret of generation %d", generation));
        }

        return SyncCryptography.encodeKept(List.of(SyncCryptography.sealKept(ring.keepKey(generation), this.client.requireOrigin(), generation, collection, name, value)));
    }

    /**
     * Seals what the account keeps under the keep key of a generation about to start as well, so a device that crashes right
     * after starting it loses nothing. No key of an older generation is ever sealed under a newer one, because a server that
     * recorded every version could then open them all with the newest.
     *
     * @param draft The generation.
     */
    public void stage(SyncCryptography.GenerationDraft draft)
    {
        KeyRing ring = this.client.requireKeyRing();
        long current = ring.getGeneration();
        if(!ring.hasVault(current))
        {
            return;
        }

        this.put(KEYS, String.valueOf(current), ring.deliverySecret(current));

        PeerAddress origin = this.client.requireOrigin();
        byte[] keepKey = SyncCryptography.keepKey(origin, draft.number(), draft.secrets().vault());
        for(String collection : KEPT)
        {
            this.replace(collection, (held, entry) ->
            {
                Opened opened = this.open(held, entry);
                if(opened == null)
                {
                    return null;
                }

                // What another device prepared stays, because its generation may be the one that starts
                List<SyncCryptography.KeptSeal> seals = new ArrayList<>(SyncCryptography.decodeKept(entry.value()).stream()
                        .filter(seal -> seal.generation() > current).toList());
                while(seals.size() >= MAX_DRAFT_SEALS)
                {
                    seals.removeFirst();
                }

                seals.addFirst(SyncCryptography.sealKept(held.keepKey(current), origin, current, collection, entry.name(), opened.value()));
                seals.add(SyncCryptography.sealKept(keepKey, origin, draft.number(), collection, entry.name(), opened.value()));
                return SyncCryptography.encodeKept(seals);
            });
        }
    }

    /**
     * Seals what is still sealed only under an older generation's keep key under the newest one, and then forgets the older
     * vault secrets, a day after they were replaced so another device's last write under them is not lost. Values no device can
     * open any more are deleted.
     */
    public void reseal()
    {
        KeyRing ring = this.client.requireKeyRing();
        long current = ring.getGeneration();
        if(!ring.hasVault(current))
        {
            return;
        }

        AccountState state = this.client.resolveOwnState();
        long now = System.currentTimeMillis();
        for(long older : ring.olderVaults())
        {
            if(now - state.getReplaced(older) < KEEP_REPLACED)
            {
                this.put(KEYS, String.valueOf(older), ring.deliverySecret(older));
            }
        }

        for(String collection : KEPT)
        {
            List<String> dead = new ArrayList<>();
            this.replace(collection, (held, entry) ->
            {
                Opened opened = this.open(held, entry);
                if(opened == null)
                {
                    long newest = SyncCryptography.decodeKept(entry.value()).stream().mapToLong(SyncCryptography.KeptSeal::generation)
                            .filter(generation -> generation < current).max().orElse(0);
                    if(newest == 0 || now - state.getReplaced(newest) > KEEP_REPLACED)
                    {
                        dead.add(entry.name());
                    }

                    return null;
                }

                return opened.generation() == held.getGeneration() ? null : this.seal(held, collection, entry.name(), opened.value());
            });
            dead.forEach(name -> this.delete(collection, name));
        }

        if(now - state.getReplaced(current - 1) > KEEP_VAULTS)
        {
            ring.forgetOlderVaults();
        }
    }

    /**
     * Replaces the stored values of a whole collection, a batch at a time, computing them again when another device wrote
     * meanwhile.
     *
     * @param collection The collection.
     * @param next Computes the stored value of an entry, null to leave it as it is.
     */
    private void replace(String collection, BiFunction<KeyRing, SyncEntry, byte[]> next)
    {
        synchronized(this.lock)
        {
            this.refresh();
            List<byte[]> ids = this.records.values().stream().filter(cached -> cached.entry().collection().equals(collection) && !cached.entry().isHead())
                    .map(cached -> cached.record().recordId()).toList();
            for(int from = 0; from < ids.size(); from += RESTORE_BATCH)
            {
                List<byte[]> batch = ids.subList(from, Math.min(ids.size(), from + RESTORE_BATCH));
                for(int attempt = 1; ; attempt++)
                {
                    try
                    {
                        this.replace(collection, batch, next);
                        break;
                    }
                    catch(SocialboxException e)
                    {
                        if(e.getError() != StandardError.SYNC_CONFLICT || attempt >= MAX_ATTEMPTS)
                        {
                            throw e;
                        }

                        this.pull();
                    }
                }
            }
        }
    }

    /**
     * Replaces the specified records in a collection, updates their revisions, and modifies the collection's head record.
     *
     * @param collection the name of the collection that contains the records to be replaced
     * @param ids a list of record IDs (as byte arrays) corresponding to the records to be replaced
     * @param next a {@code BiFunction} that provides the new value for a record, taking a {@code KeyRing} and a {@code SyncEntry} as input
     */
    private void replace(String collection, List<byte[]> ids, BiFunction<KeyRing, SyncEntry, byte[]> next)
    {
        KeyRing ring = this.client.requireKeyRing();
        PeerAddress origin = this.client.requireOrigin();
        byte[] indexKey = ring.indexKey();
        long generation = ring.getGeneration();
        byte[] syncKey = ring.syncKey(generation);
        byte[] headId = SyncCryptography.recordId(indexKey, collection, "");
        Cached headRecord = this.records.get(HEX.formatHex(headId));
        if(headRecord == null)
        {
            return;
        }

        Head head = Head.decode(headRecord.entry().value());
        byte[] digest = head.digest();
        List<SyncWrite> writes = new ArrayList<>();
        List<SyncEntry> entries = new ArrayList<>();
        for(byte[] recordId : ids)
        {
            Cached cached = this.records.get(HEX.formatHex(recordId));
            byte[] stored = cached == null ? null : next.apply(ring, cached.entry());
            if(stored == null)
            {
                continue;
            }

            long revision = cached.record().revision();
            SyncEntry entry = new SyncEntry(collection, cached.entry().name(), stored);
            digest = SyncCryptography.digestSubtract(digest, SyncCryptography.digestTerm(indexKey, recordId, revision));
            digest = SyncCryptography.digestAdd(digest, SyncCryptography.digestTerm(indexKey, recordId, revision + 1));
            writes.add(new SyncWrite(recordId, revision, generation, SyncCryptography.sealRecord(syncKey, origin, recordId, revision + 1, generation, entry)));
            entries.add(entry);
        }

        if(writes.isEmpty())
        {
            return;
        }

        long headRevision = headRecord.record().revision();
        Head newHead = new Head(head.head() + 1, head.count(), digest);
        SyncEntry headEntry = new SyncEntry(collection, "", newHead.encode());
        writes.add(new SyncWrite(headId, headRevision, generation, SyncCryptography.sealRecord(syncKey, origin, headId, headRevision + 1, generation, headEntry)));
        entries.add(headEntry);
        List<SyncChange> changes = this.put(writes);
        for(int i = 0; i < writes.size(); i++)
        {
            SyncWrite write = writes.get(i);
            this.records.put(HEX.formatHex(write.recordId()), new Cached(new SyncRecord(write.recordId(), write.expectedRevision() + 1, generation, write.value(),
                    changes.get(i).modseq()), entries.get(i)));
        }

        this.heads.put(collection, newHead.head());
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

        Map<String, Long> pins = new HashMap<>(this.heads);
        // Kept apart from this session's own pins, so what a stolen session claimed ends with the generation it started
        this.expected.forEach((collection, head) -> pins.merge(collection, head, Math::max));
        for(Map.Entry<String, Long> seen : pins.entrySet())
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
     * Returns the heads of the collections as this session last verified them, for its heartbeat.
     *
     * @return The heads, without the heartbeats' own collection.
     */
    public List<Heartbeat.CollectionHead> verifiedHeads()
    {
        return this.verified;
    }

    /**
     * Sets the heads the newest generation came with, below which no collection may be.
     *
     * @param heads The heads.
     */
    public void expect(Map<String, Long> heads)
    {
        this.expected = heads;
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
