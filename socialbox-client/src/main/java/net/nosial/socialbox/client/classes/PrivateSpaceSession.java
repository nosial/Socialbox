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

import net.nosial.socialbox.exceptions.TransportException;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceRecordInterface;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.UsageEntry;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.spaces.SpaceKeySlot;
import net.nosial.socialbox.objects.spaces.SpaceKeys;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.objects.spaces.SpaceLogHead;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.LongFunction;

public final class PrivateSpaceSession<R extends SpaceRecordInterface> implements AutoCloseable
{
    private final SpaceAddressInterface space;
    private final Class<R> recordType;
    private final byte[] nonce;
    private final List<SpaceSecrets> secrets;
    private final ServerResolver resolver;
    private final SocialboxClient account;
    private SocialboxClient anonymous;
    private final Map<UUID, Opened<R>> records;
    private final List<Opened<R>> ordered;
    private long generation;
    private static final AtomicLong GENERATIONS = new AtomicLong();
    private final Map<Long, List<SealedRecord>> pending;
    private final Function<R, RecordClass> classifier;
    private final Set<Long> unproven;
    private final List<Given> given;

    private byte[] ownerSecret;
    private long cursor;
    private boolean offline;
    private boolean kept;
    private final List<byte[]> heads = new ArrayList<>();

    /**
     * A record that opened.
     *
     * @param record The record.
     * @param modseq Its position in the space's stream.
     * @param stored When the origin stored it (ms).
     */
    public record Opened<R>(R record, long modseq, long stored)
    {
        /**
         * Returns whether a signed time is not later than the origin stored the record, within the clock skew. Nobody
         * can write such a time while muted or banned and date it past the end, even with nothing placed after it.
         *
         * @param time The signed time (ms).
         * @param skew The clock skew allowed (ms).
         * @return True if it fits.
         */
        public boolean isStoredAfter(long time, long skew)
        {
            return this.stored <= 0 || time <= this.stored + skew;
        }
    }

    /**
     * Makes the session of a private space. It connects to the origin with a new anonymous session on first use, so what this
     * device kept can be read without it.
     *
     * @param account The member's client, for its resolver and pinned host keys.
     * @param space The space.
     * @param nonce The space's creation nonce.
     * @param secrets The secrets the member holds.
     * @param ownerSecret The owner secret, when this account owns the space; null otherwise.
     * @param recordType The type of the space's records.
     * @param classifier Tells governance records (kept for good) from content (removed by the space's cleanup).
     */
    public PrivateSpaceSession(SocialboxClient account, SpaceAddressInterface space, byte[] nonce, List<SpaceSecrets> secrets, byte[] ownerSecret,
                               Class<R> recordType, Function<R, RecordClass> classifier)
    {
        this.recordType = recordType;
        this.classifier = classifier;
        this.pending = new HashMap<>();
        this.unproven = new HashSet<>();
        this.given = new ArrayList<>();
        this.ownerSecret = ownerSecret;
        this.space = space;
        this.nonce = nonce;
        this.secrets = new ArrayList<>(secrets);
        this.secrets.sort(Comparator.comparingLong(SpaceSecrets::epoch));
        this.resolver = account.getResolver();
        this.account = account;
        this.records = new LinkedHashMap<>();
        this.ordered = new ArrayList<>();
        this.heads.add(SpaceCryptography.streamStart(space));
        this.generation = GENERATIONS.incrementAndGet();
    }

    /**
     * Creates the private space on its origin from this session's first secrets. It registers the keys of epoch 1 and
     * the owner key, proving the administrator key. The name must already be derived from them.
     *
     * @param ownerKey The owner key.
     */
    public void create(TypedKey ownerKey)
    {
        SpaceSecrets first = this.current();
        TypedKey access = SpaceCryptography.accessKey(this.space.spaceType(), this.nonce, first.epoch(), first.member()).publicKey();
        TypedKey admin = SpaceCryptography.adminKey(this.space.spaceType(), this.nonce, first.epoch(), first.admin()).publicKey();
        this.client().call(StandardMethod.SPACES_CREATE, AbstractMethods.parameters("space", this.space.toString(), "nonce", this.nonce,
                "access_key", access, "admin_key", admin, "owner_key", ownerKey, "proof", this.proof(StandardMethod.SPACES_CREATE.getName(),
                        SpaceCryptography.digestCreate(this.nonce, access, admin, ownerKey), true)), Boolean.class);
    }

    /**
     * Tells the origin the space's Auto Cleanup and its picture (as its signed settings say), proving the administrator
     * key, or the owner key when this member owns the space.
     *
     * @param cleanup The cleanup (ms), 0 for none.
     * @param picture The picture, null for none.
     * @param image The image of a new picture, null when the origin has it already.
     */
    public void setPolicy(long cleanup, Picture picture, byte[] image)
    {
        String method = StandardMethod.SPACES_SET_POLICY.getName();
        UUID pictureUuid = picture == null ? null : picture.pictureUuid();
        byte[] sealed = image == null ? null : Pictures.seal(picture, image);
        byte[] digest = SpaceCryptography.digestPolicy(cleanup, pictureUuid, sealed);
        SpaceProof proof = this.managerProof(method, digest);
        this.client().call(StandardMethod.SPACES_SET_POLICY, AbstractMethods.parameters("space", this.space.toString(), "cleanup", cleanup,
                "picture_uuid", pictureUuid, "picture", sealed, "proof", proof), Boolean.class);
    }

    /**
     * Deletes sealed records from the origin (records the space's log no longer needs, such as removed content),
     * proving the administrator key, or the owner key when this member owns the space.
     *
     * @param recordUuids The records, at most 256.
     * @return How many records the origin deleted.
     */
    public int purge(List<UUID> recordUuids)
    {
        String method = StandardMethod.SPACES_DELETE_RECORDS.getName();
        byte[] digest = SpaceCryptography.digestPurge(recordUuids);
        SpaceProof proof = this.managerProof(method, digest);
        return this.client().call(StandardMethod.SPACES_DELETE_RECORDS, AbstractMethods.parameters("space", this.space.toString(), "record_uuids",
                recordUuids, "proof", proof), Integer.class);
    }

    /**
     * Tells the origin the owner deleted the space (after its sealed {@code delete} entry is written), proving the
     * owner key. The origin then takes nothing more for it and removes its content.
     *
     * @return True if the origin deleted it now, false if it was deleted before.
     * @throws SocialboxException With FORBIDDEN if this member does not hold the owner key.
     */
    public boolean delete()
    {
        if(this.getOwnerSecret() == null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN,
                    "Only the owner deletes the space");
        }

        String method = StandardMethod.SPACES_DELETE.getName();
        return this.client().call(StandardMethod.SPACES_DELETE, AbstractMethods.parameters("space", this.space.toString(), "proof",
                this.ownerProof(method, SpaceCryptography.digestDelete(this.space.toString()))), Boolean.class);
    }

    /**
     * Returns the space's quota usage at its origin, for its administrators and owner.
     *
     * @return The usage.
     */
    public UsageEntry usage()
    {
        String method = StandardMethod.SPACES_GET_USAGE.getName();
        byte[] digest = SpaceCryptography.digestContainer(this.space.toString());
        SpaceProof proof = this.managerProof(method, digest);
        return this.client().call(StandardMethod.SPACES_GET_USAGE, AbstractMethods.parameters("space", this.space.toString(), "proof", proof),
                UsageEntry.class);
    }

    /**
     * Returns the newest secrets held.
     *
     * @return The secrets.
     */
    public synchronized SpaceSecrets current()
    {
        return this.secrets.getLast();
    }

    /**
     * Returns every secret held.
     *
     * @return The secrets, oldest first.
     */
    public synchronized List<SpaceSecrets> getSecrets()
    {
        return List.copyOf(this.secrets);
    }

    /**
     * Adds the secrets of a new epoch.
     *
     * @param next The secrets.
     */
    public synchronized void addSecrets(SpaceSecrets next)
    {
        this.secrets.removeIf(held -> held.epoch() == next.epoch());
        this.secrets.add(next);
        this.secrets.sort(Comparator.comparingLong(SpaceSecrets::epoch));
        // Records of the epoch may open now, so what was replayed from the records is out of date
        this.generation = GENERATIONS.incrementAndGet();
    }

    /**
     * Forgets the secrets of an epoch, which the space's log did not commit to.
     *
     * @param epoch The epoch.
     */
    public synchronized void removeSecrets(long epoch)
    {
        if(this.secrets.removeIf(held -> held.epoch() == epoch))
        {
            this.generation = GENERATIONS.incrementAndGet();
        }
    }

    /**
     * Makes a proof for a call on this session, with the current member key, or the administrator key if asked.
     *
     * @param method The method.
     * @param digest The digest of the call's arguments.
     * @param admin Whether to use the administrator key.
     * @return The proof.
     * @throws SocialboxException If an administrator proof is asked without the administrator secret.
     */
    public SpaceProof proof(String method, byte[] digest, boolean admin)
    {
        SpaceSecrets secrets = this.current();
        if(admin && secrets.admin() == null)
        {
            throw new CryptographyException("Only owners and administrators who manage members hold this space's administrator key");
        }

        SigningKeyPair key = admin ? SpaceCryptography.adminKey(this.space.spaceType(), this.nonce, secrets.epoch(), secrets.admin()) :
                SpaceCryptography.accessKey(this.space.spaceType(), this.nonce, secrets.epoch(), secrets.member());
        return SpaceCryptography.prove(key, admin, this.space, secrets.epoch(), this.client().getSessionInfo().sessionUuid(), method, digest);
    }

    /**
     * Makes a proof for a call on this session with the space's owner key.
     *
     * @param method The method.
     * @param digest The digest of the call's arguments.
     * @return The proof.
     * @throws SocialboxException If this account does not hold the owner secret.
     */
    public synchronized SpaceProof ownerProof(String method, byte[] digest)
    {
        if(this.ownerSecret == null)
        {
            throw new CryptographyException("Only the owner holds this space's owner key");
        }

        return SpaceCryptography.proveOwner(SpaceCryptography.ownerKey(this.space.spaceType(), this.nonce, this.ownerSecret), this.space, this.current().epoch(),
                this.client().getSessionInfo().sessionUuid(), method, digest);
    }

    /**
     * Returns the owner secret, when this account owns the space.
     *
     * @return The secret, or null.
     */
    public synchronized byte[] getOwnerSecret()
    {
        return this.ownerSecret == null ? null : this.ownerSecret.clone();
    }

    /**
     * Replaces the space's owner key with one derived from a new owner secret, proving the current one. A new owner
     * does this at once with the secret the previous owner handed it, so that secret stops working.
     *
     * @param received The current owner secret.
     * @param next The new owner secret.
     */
    public synchronized void setOwnerKey(byte[] received, byte[] next)
    {
        byte[] previous = this.ownerSecret;
        this.ownerSecret = received;
        try
        {
            TypedKey key = SpaceCryptography.ownerKey(this.space.spaceType(), this.nonce, next).publicKey();
            this.client().call(StandardMethod.SPACES_SET_OWNER_KEY, AbstractMethods.parameters("space", this.space.toString(), "owner_key", key, "proof",
                this.ownerProof(StandardMethod.SPACES_SET_OWNER_KEY.getName(), SpaceCryptography.digestSetOwnerKey(key))), Boolean.class);
        }
        catch(RuntimeException e)
        {
            // A secret the origin refused is not the owner's, so the one held before stays
            this.ownerSecret = previous;
            throw e;
        }

        this.ownerSecret = next;
    }

    /**
     * Takes the owner secret another device of this account set.
     *
     * @param secret The secret.
     */
    public synchronized void adoptOwnerSecret(byte[] secret)
    {
        this.ownerSecret = secret;
    }

    /**
     * Forgets the owner secret, once the space is handed on.
     */
    public synchronized void dropOwnerSecret()
    {
        this.ownerSecret = null;
    }

    /**
     * Returns an encoded proof for a files call on the space's media container.
     *
     * @param method The files method ({@code filesCreate} or {@code filesOpen}).
     * @return The encoded proof.
     */
    public byte[] containerProof(String method)
    {
        return Codec.encode(Encoding.MSGPACK, this.proof(method, SpaceCryptography.digestContainer(this.space.container()), false));
    }

    /**
     * Seals and appends records under the current epoch.
     *
     * @param records The records.
     */
    public void put(List<R> records)
    {
        SpaceSecrets secrets = this.current();
        this.putSealed(records.stream().map(record -> this.seal(secrets, Uuids.generate(), record)).toList());
    }

    /**
     * Seals and appends one record whose identifier and epoch something in it is bound to.
     *
     * @param secrets The secrets of the epoch.
     * @param recordUuid The record's identifier.
     * @param record The record.
     */
    public void put(SpaceSecrets secrets, UUID recordUuid, R record)
    {
        this.putSealed(List.of(this.seal(secrets, recordUuid, record)));
    }

    /**
     * Seals a record under the current epoch.
     *
     * @param secrets The secrets of the epoch.
     * @param recordUuid The record's identifier.
     * @param record The record.
     * @return The sealed record.
     */
    private SealedRecord seal(SpaceSecrets secrets, UUID recordUuid, R record)
    {
        byte[] key = SpaceCryptography.contentKey(this.space.spaceType(), this.nonce, secrets.epoch(), secrets.member());
        RecordClass recordClass = this.classifier.apply(record);
        List<UUID> files = recordClass == RecordClass.LOG ? List.of() : record.files().stream().filter(file -> file.isAt(this.space))
                .map(FileReference::fileUuid).distinct().toList();
        return new SealedRecord(recordUuid, secrets.epoch(), recordClass, SpaceCryptography.seal(key, this.space, secrets.epoch(), recordUuid,
                Codec.encode(Encoding.MSGPACK, record)), 0, 0, files);
    }

    /**
     * Sends sealed records to the origin, proving the current member key.
     *
     * @param sealed The sealed records.
     */
    private void putSealed(List<SealedRecord> sealed)
    {
        this.client().call(StandardMethod.SPACES_PUT_RECORDS, AbstractMethods.parameters("space", this.space.toString(), "records", sealed,
                "proof", this.proof(StandardMethod.SPACES_PUT_RECORDS.getName(), SpaceCryptography.digestPut(sealed), false)), new TypeReference<List<Object>>() {});
    }

    /**
     * Fetches the records that arrived since the last call and opens those of epochs this member holds; records that
     * do not open are skipped (they harm nobody but their writer).
     *
     * @return Every record opened so far, in stream order.
     */
    public synchronized List<Opened<R>> sync()
    {
        this.fetch();
        return this.opened(0);
    }

    /**
     * Fetches the records that arrived since the last call and opens those of epochs this member holds, without
     * copying what was opened (see {@link #opened(int)}). While the origin cannot be reached, the records
     * this device kept stand in for it.
     */
    public synchronized void fetch()
    {
        LocalHistory history = this.account.getHistory();
        while(true)
        {
            long after = this.cursor;
            CursorPage<SealedRecord> page;
            try
            {
                page = this.client().call(StandardMethod.SPACES_GET_RECORDS, AbstractMethods.parameters("space", this.space.toString(),
                    "after", after, "proof", this.proof(StandardMethod.SPACES_GET_RECORDS.getName(), SpaceCryptography.digestGet(after, 0), false)),
                    new TypeReference<>() {});
            }
            catch(TransportException e)
            {
                this.offline = true;
                if(this.records.isEmpty() && this.pending.isEmpty() && history != null)
                {
                    this.kept = true;
                    history.records(this.space.toString()).forEach(this::read);
                }

                if(this.records.isEmpty() && this.pending.isEmpty())
                {
                    throw e;
                }

                return;
            }
            catch(SocialboxException e)
            {
                if(e.getError() == StandardError.ACCESS_INVALID && this.follow())
                {
                    continue;
                }

                throw e;
            }

            this.offline = false;
            if(this.kept)
            {
                this.kept = false;
                this.records.clear();
                this.ordered.clear();
                this.pending.clear();
                this.given.clear();
                this.heads.subList(1, this.heads.size()).clear();
                this.generation = GENERATIONS.incrementAndGet();
            }

            if(history != null)
            {
                history.keepRecords(this.space.toString(), page.items());
            }

            for(SealedRecord sealed : page.items())
            {
                this.read(sealed);
            }

            this.cursor = page.cursor();
            if(!page.more())
            {
                return;
            }
        }
    }

    /**
     * Reads a sealed record, opening it if the epoch's secrets are known, or keeping it for when they arrive.
     *
     * @param sealed The sealed record.
     */
    private void read(SealedRecord sealed)
    {
        if(sealed.recordClass() != RecordClass.CONTENT)
        {
            this.heads.add(SpaceCryptography.streamNext(this.heads.getLast(), sealed.recordUuid(), Cryptography.hash(sealed.sealed())));
        }

        this.open(sealed);
    }

    /**
     * Returns how far this device read the space's log.
     *
     * @return The head.
     */
    public synchronized SpaceLogHead getLogHead()
    {
        return new SpaceLogHead(this.heads.size() - 1L, this.heads.getLast());
    }

    /**
     * Returns whether an author read the same log as this device up to the head it names.
     *
     * @param head The head.
     * @return False if it read another log, or records the origin withholds from this device.
     */
    public synchronized boolean agrees(SpaceLogHead head)
    {
        return head.position() >= 0 && head.position() < this.heads.size() && head.is(head.position(), this.heads.get((int) head.position()));
    }

    /**
     * Returns whether the space's origin could not be reached when it was last asked, so the records are those this device has.
     *
     * @return True while it is out of reach.
     */
    public synchronized boolean isOffline()
    {
        return this.offline;
    }

    /**
     * Returns the records opened so far from a position on, in stream order. While {@link #getGeneration()} stays the
     * same, records are only ever added at the end, so a reader that replayed the first ones needs only the rest.
     *
     * @param from The position of the first record returned.
     * @return The records.
     */
    public synchronized List<Opened<R>> opened(int from)
    {
        return new ArrayList<>(this.ordered.subList(Math.min(from, this.ordered.size()), this.ordered.size()));
    }

    /**
     * Returns how many records opened so far.
     *
     * @return The count.
     */
    public synchronized int size()
    {
        return this.ordered.size();
    }

    /**
     * Returns the generation of the opened records. It changes whenever a record opened out of stream order (one whose
     * epoch became known later) or new secrets arrived, so what was replayed from earlier records may no longer hold;
     * unique across sessions.
     *
     * @return The generation.
     */
    public synchronized long getGeneration()
    {
        return this.generation;
    }

    /**
     * Keeps a record that opened, in stream order. If it opened out of order, the ordered list is rebuilt and the
     * generation changed.
     *
     * @param recordUuid The record's identifier.
     * @param opened The record that opened.
     */
    private void keep(UUID recordUuid, Opened<R> opened)
    {
        Opened<R> replaced = this.records.put(recordUuid, opened);
        if(replaced == null && (this.ordered.isEmpty() || this.ordered.getLast().modseq() <= opened.modseq()))
        {
            this.ordered.add(opened);
            return;
        }

        // Out of order (an epoch learned later) or a record sent again, so sort again and replay from the start
        this.ordered.clear();
        this.ordered.addAll(this.records.values());
        this.ordered.sort(Comparator.comparingLong(Opened::modseq));
        this.generation = GENERATIONS.incrementAndGet();
    }

    /**
     * Opens a record with its epoch's secrets, or keeps it for when they become known; an epoch chain link teaches the
     * previous epoch's secret, and the records waiting for it are opened then.
     */
    private void open(SealedRecord sealed)
    {
        SpaceSecrets secrets = this.secrets.stream().filter(held -> held.epoch() == sealed.epoch()).findFirst().orElse(null);
        if(secrets == null)
        {
            this.pending.computeIfAbsent(sealed.epoch(), epoch -> new ArrayList<>()).add(sealed);
            return;
        }

        byte[] key = SpaceCryptography.contentKey(this.space.spaceType(), this.nonce, secrets.epoch(), secrets.member());
        if(sealed.recordClass() != RecordClass.CONTENT)
        {
            try
            {
                SpaceSecrets previous = SpaceCryptography.openLink(key, this.space, sealed.epoch(), sealed.recordUuid(), sealed.sealed());
                if(this.secrets.stream().noneMatch(held -> held.epoch() == previous.epoch()))
                {
                    this.addSecrets(previous);
                    List<SealedRecord> waiting = this.pending.remove(previous.epoch());
                    if(waiting != null)
                    {
                        waiting.forEach(this::open);
                    }
                }

                return;
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException ignored)
            {
                // Not a link but an ordinary record
            }
        }

        try
        {
            byte[] plaintext = SpaceCryptography.open(key, this.space, sealed.epoch(), sealed.recordUuid(), sealed.sealed());
            R record = Codec.decode(Encoding.MSGPACK, plaintext, this.recordType);
            this.keep(sealed.recordUuid(), new Opened<>(record, sealed.modseq(), sealed.stored()));
            this.openGiven(sealed, record);
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException ignored)
        {
            // Garbage only harms its writer
        }
    }

    /**
     * Asks the origin for the key slots after an epoch this member holds.
     *
     * @param held The secrets of that epoch.
     * @param tags The tags of the slots it could have.
     * @return What the origin holds.
     */
    private SpaceKeys keysAfter(SpaceSecrets held, List<byte[]> tags)
    {
        String method = StandardMethod.SPACES_GET_KEYS.getName();
        SigningKeyPair key = SpaceCryptography.accessKey(this.space.spaceType(), this.nonce, held.epoch(), held.member());
        SpaceProof proof = SpaceCryptography.prove(key, false, this.space, held.epoch(), this.client().getSessionInfo().sessionUuid(), method,
                SpaceCryptography.digestGetKeys(held.epoch(), tags));
        return this.client().call(StandardMethod.SPACES_GET_KEYS, AbstractMethods.parameters("space", this.space.toString(), "epoch", held.epoch(), "tags", tags,
                "proof", proof), SpaceKeys.class);
    }

    /**
     * Goes on to the next epoch with the key slot this account has in it. Its secrets are only tried. Whoever replays the
     * space keeps them when the log names their keys ({@link #prove}) and drops them otherwise.
     *
     * @return True if a slot opened.
     */
    private boolean follow()
    {
        SpaceSecrets held = this.current();
        Map<Long, KeyExchangeKeyPair> keys = this.account.encryptionKeyPairs();
        SpaceKeys found = this.keysAfter(held, this.tags(held.epoch() + 1, held, keys));
        if(found.slots().isEmpty() && found.epoch() > held.epoch() && found.base() != held.epoch())
        {
            // An owner's rekey may start from an older epoch, whose secret this member may hold as well
            SpaceSecrets base = this.secrets.stream().filter(secret -> secret.epoch() == found.base()).findFirst().orElse(null);
            if(base == null)
            {
                return false;
            }

            return this.take(this.keysAfter(held, this.tags(found.epoch(), base, keys)), base, keys);
        }

        return this.take(found, held, keys);
    }

    /**
     * Returns the tags of the key slots this account could have in an epoch.
     *
     * @param epoch The epoch.
     * @param base The secrets of the previous epoch.
     * @param keys The account's encryption keys.
     * @return The tags.
     */
    private List<byte[]> tags(long epoch, SpaceSecrets base, Map<Long, KeyExchangeKeyPair> keys)
    {
        return keys.keySet().stream().map(generation -> SpaceCryptography.slotTag(this.space.spaceType(), this.nonce, epoch, base.member(),
                this.account.getAddress(), generation)).toList();
    }

    /**
     * Opens a key slot for this account and adds the secrets of the epoch to the session.
     *
     * @param found The key slots the origin holds.
     * @param base The secrets of the previous epoch.
     * @param keys The account's encryption keys.
     * @return True if a slot opened.
     */
    private boolean take(SpaceKeys found, SpaceSecrets base, Map<Long, KeyExchangeKeyPair> keys)
    {
        for(SpaceKeySlot slot : found.slots())
        {
            for(Map.Entry<Long, KeyExchangeKeyPair> key : keys.entrySet())
            {
                if(!slot.isWellFormed() || !Arrays.equals(slot.tag(), SpaceCryptography.slotTag(this.space.spaceType(), this.nonce, found.epoch(), base.member(),
                        this.account.getAddress(), key.getKey())))
                {
                    continue;
                }

                try
                {
                    SpaceSecrets next = SpaceCryptography.openSlot(this.space, found.epoch(), slot, this.account.getAddress(), key.getValue());
                    this.addSecrets(next);
                    this.unproven.add(next.epoch());
                    return true;
                }
                catch(CryptographyException ignored)
                {
                    // Not made for this account, whatever its tag says
                }
            }
        }

        return false;
    }

    /**
     * Keeps the secrets taken from key slots whose keys the space's log names and drops the others. The caller has replayed the
     * log with them, because the entry that names an epoch's keys is sealed in that epoch.
     *
     * @param epochKeys Returns the keys the log names for an epoch.
     * @return True if secrets were kept.
     * @throws SocialboxException With ACCESS_INVALID if some were dropped.
     */
    public synchronized boolean prove(LongFunction<byte[]> epochKeys)
    {
        if(this.unproven.isEmpty())
        {
            return false;
        }

        boolean dropped = false;
        for(SpaceSecrets held : this.getSecrets())
        {
            if(this.unproven.contains(held.epoch()) && !SpaceCryptography.matches(this.space.spaceType(), this.nonce, held, epochKeys.apply(held.epoch())))
            {
                this.removeSecrets(held.epoch());
                dropped = true;
            }
        }

        this.unproven.clear();
        if(dropped)
        {
            throw new SocialboxException(StandardError.ACCESS_INVALID, "The space's log does not name the keys this account was given");
        }

        return true;
    }

    /**
     * Returns the secrets that records opened so far carry for this account beside a log entry, oldest first.
     *
     * @return The secrets with the epoch of their record.
     */
    public synchronized List<Given> getGiven()
    {
        return List.copyOf(this.given);
    }

    /**
     * A secret given to this account beside a log entry.
     *
     * @param epoch The epoch of the record.
     * @param secret The secret, the administrator secret of that epoch or the owner secret.
     */
    public record Given(long epoch, byte[] secret)
    {
    }

    /**
     * Opens what a record carries for this account beside its entry.
     */
    private void openGiven(SealedRecord sealed, R record)
    {
        if(record.keys() == null || record.entry() == null || !this.account.getAddress().equals(record.keys().recipient()))
        {
            return;
        }

        for(KeyExchangeKeyPair key : this.account.encryptionKeyPairs().values())
        {
            try
            {
                this.given.add(new Given(sealed.epoch(), SpaceCryptography.openBeside(this.space, sealed.epoch(), sealed.recordUuid(), record.keys(), key)));
                return;
            }
            catch(CryptographyException ignored)
            {
                // Sealed to another generation of the account's key
            }
        }
    }

    /**
     * Moves the space to the next epoch's keys, proving the current administrator key, or the owner key when this account
     * owns the space, and starts using them. The key slots are stored first. The epoch then starts in one step with the entry that
     * names its keys, so a client that fails halfway leaves the space as it was.
     *
     * @param next The next epoch's secrets (member and administrator).
     * @param slots The key slots of everyone who is to have them.
     * @param entry The record with the {@code rekey} entry.
     * @param chain Whether members of the new epoch may read earlier ones. If so, a link sealing the previous epoch's
     *              member secret under the new keys is stored too, so invitations and slots carry only the current secrets.
     * @param seen The position up to which this member read the space.
     * @throws SocialboxException With CONFLICT if somebody else was first.
     */
    public void rekey(SpaceSecrets next, List<SpaceKeySlot> slots, R entry, boolean chain, long seen)
    {
        SpaceSecrets previous = this.current();
        UUID keysUuid = Uuids.generate();
        int most = ProtocolConstant.SPACE_KEYS_MAX_SLOTS.getInt();
        for(int from = 0; from < slots.size(); from += most)
        {
            List<SpaceKeySlot> part = slots.subList(from, Math.min(slots.size(), from + most));
            this.client().call(StandardMethod.SPACES_PUT_KEYS, AbstractMethods.parameters("space", this.space.toString(), "keys_uuid", keysUuid, "epoch", next.epoch(),
                    "base", previous.epoch(), "slots", part, "proof", this.managerProof(StandardMethod.SPACES_PUT_KEYS.getName(),
                            SpaceCryptography.digestPutKeys(keysUuid, next.epoch(), previous.epoch(), part))), Boolean.class);
        }

        List<SealedRecord> records = new ArrayList<>();
        records.add(this.seal(next, Uuids.generate(), entry));
        if(chain)
        {
            UUID recordUuid = Uuids.generate();
            byte[] key = SpaceCryptography.contentKey(this.space.spaceType(), this.nonce, next.epoch(), next.member());
            records.add(new SealedRecord(recordUuid, next.epoch(), RecordClass.LOG, SpaceCryptography.sealLink(key, this.space, next.epoch(), recordUuid,
                    previous), 0, 0));
        }

        TypedKey access = SpaceCryptography.accessKey(this.space.spaceType(), this.nonce, next.epoch(), next.member()).publicKey();
        TypedKey admin = SpaceCryptography.adminKey(this.space.spaceType(), this.nonce, next.epoch(), next.admin()).publicKey();
        this.client().call(StandardMethod.SPACES_REKEY, AbstractMethods.parameters("space", this.space.toString(), "epoch", next.epoch(), "access_key", access,
                "admin_key", admin, "keys_uuid", keysUuid, "seen", seen, "records", records, "proof", this.managerProof(StandardMethod.SPACES_REKEY.getName(),
                        SpaceCryptography.digestRekey(next.epoch(), access, admin, keysUuid, seen, records))), Boolean.class);
        this.addSecrets(next);
    }

    /**
     * Makes a proof with the owner key when this account owns the space, and with the administrator key otherwise.
     */
    private SpaceProof managerProof(String method, byte[] digest)
    {
        return this.getOwnerSecret() != null ? this.ownerProof(method, digest) : this.proof(method, digest, true);
    }

    /**
     * Returns the position up to which this session read the space.
     *
     * @return The position.
     */
    public synchronized long getPosition()
    {
        return this.cursor;
    }

    /**
     * Returns the space's anonymous client, opening a new anonymous session when the connection was lost (the origin
     * cannot tie the new session to the old one either).
     */
    private synchronized SocialboxClient client()
    {
        if(this.anonymous == null || !this.anonymous.isConnected())
        {
            if(this.anonymous != null)
            {
                this.anonymous.close();
            }

            this.anonymous = SocialboxClient.builder().server(this.space.domain()).resolver(this.resolver)
                    .via(this.account.proxies(this.space.domain()) ? this.account : null).connect();
        }

        return this.anonymous;
    }

    /**
     * Returns the anonymous client of the space's origin, for its media.
     *
     * @return The client.
     */
    public SocialboxClient getClient()
    {
        return this.client();
    }

    /**
     * Returns the space's creation nonce.
     *
     * @return The nonce.
     */
    public byte[] getNonce()
    {
        return this.nonce.clone();
    }

    @Override
    public synchronized void close()
    {
        if(this.anonymous != null)
        {
            this.anonymous.close();
        }
    }
}
