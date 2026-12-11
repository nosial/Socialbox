package net.nosial.socialbox.client.classes;

import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.UsageEntry;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

public final class PrivateSpaceSession<R> implements AutoCloseable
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
    private static final int MAX_RECOVERY = 256;

    private byte[] ownerSecret;
    private long cursor;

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
     * Connects to a private space's origin with a new anonymous session.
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
        this.ownerSecret = ownerSecret;
        this.space = space;
        this.nonce = nonce;
        this.secrets = new ArrayList<>(secrets);
        this.secrets.sort(Comparator.comparingLong(SpaceSecrets::epoch));
        this.resolver = account.getResolver();
        this.account = account;
        this.anonymous = SocialboxClient.builder().server(space.domain()).resolver(this.resolver).via(account.proxies(space.domain()) ? account : null)
                .connect();
        this.records = new LinkedHashMap<>();
        this.ordered = new ArrayList<>();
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
     * Tells the origin the space's Auto Cleanup and which container file is its picture (as its signed settings say),
     * proving the administrator key, or the owner key when this member owns the space. The origin keeps the picture
     * whatever its age.
     *
     * @param cleanup The cleanup (ms), 0 for none.
     * @param pictureUuid The picture's file in the space's container, null for none.
     */
    public void setPolicy(long cleanup, UUID pictureUuid)
    {
        String method = StandardMethod.SPACES_SET_POLICY.getName();
        byte[] digest = SpaceCryptography.digestPolicy(cleanup, pictureUuid);
        SpaceProof proof = this.getOwnerSecret() != null ? this.ownerProof(method, digest) : this.proof(method, digest, true);
        this.client().call(StandardMethod.SPACES_SET_POLICY, AbstractMethods.parameters("space", this.space.toString(), "cleanup", cleanup,
                "picture_uuid", pictureUuid, "proof", proof), Boolean.class);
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
        SpaceProof proof = this.getOwnerSecret() != null ? this.ownerProof(method, digest) : this.proof(method, digest, true);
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
        SpaceProof proof = this.getOwnerSecret() != null ? this.ownerProof(method, digest) : this.proof(method, digest, true);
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
        byte[] key = SpaceCryptography.contentKey(this.space.spaceType(), this.nonce, secrets.epoch(), secrets.member());
        List<SealedRecord> sealed = new ArrayList<>();
        for(R record : records)
        {
            UUID recordUuid = Uuids.generate();
            sealed.add(new SealedRecord(recordUuid, secrets.epoch(), this.classifier.apply(record), SpaceCryptography.seal(key, this.space, secrets.epoch(),
                    recordUuid, Codec.encode(Encoding.MSGPACK, record)), 0, 0));
        }

        this.putSealed(sealed);
    }

    /**
     * Appends sealed records.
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
     * copying what was opened (see {@link #opened(int)}).
     */
    public synchronized void fetch()
    {
        while(true)
        {
            long after = this.cursor;
            CursorPage<SealedRecord> page = this.client().call(StandardMethod.SPACES_GET_RECORDS, AbstractMethods.parameters("space", this.space.toString(),
                    "after", after, "proof", this.proof(StandardMethod.SPACES_GET_RECORDS.getName(), SpaceCryptography.digestGet(after, 0), false)),
                    new TypeReference<>() {});
            for(SealedRecord sealed : page.items())
            {
                this.open(sealed);
            }

            this.cursor = page.cursor();
            if(!page.more())
            {
                return;
            }
        }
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
     * Keeps an opened record in stream order, as a stable sort by place of the records in the order they opened.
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
            this.keep(sealed.recordUuid(), new Opened<>(Codec.decode(Encoding.MSGPACK, plaintext, this.recordType), sealed.modseq(),
                    sealed.stored()));
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException ignored)
        {
            // Garbage only harms its writer
        }
    }

    /**
     * Moves the space to the next epoch's keys, proving the current administrator key (or the owner key, which the
     * owner holds whatever an administrator did), and starts using them. An owner who was rekeyed out by an
     * administrator does not know the newest epoch; it moves past it.
     *
     * @param next The next epoch's secrets (member and administrator).
     * @param chain Whether members of the new epoch may read earlier ones. If so, a link sealing the previous epoch's
     *              member secret under the new keys is appended, so invitations carry only the current secrets.
     * @return The secrets in force, whose epoch may be past the one asked for when the owner recovered the space.
     */
    public SpaceSecrets rekey(SpaceSecrets next, boolean chain)
    {
        SpaceSecrets previous = this.current();
        boolean owner = this.getOwnerSecret() != null;
        for(int attempt = 0; ; attempt++)
        {
            SigningKeyPair access = SpaceCryptography.accessKey(this.space.spaceType(), this.nonce, next.epoch(), next.member());
            SigningKeyPair admin = SpaceCryptography.adminKey(this.space.spaceType(), this.nonce, next.epoch(), next.admin());
            byte[] digest = SpaceCryptography.digestRekey(next.epoch(), access.publicKey(), admin.publicKey());
            String method = StandardMethod.SPACES_REKEY.getName();
            SpaceProof proof = owner ? this.ownerProof(method, digest) : this.proof(method, digest, true);
            try
            {
                this.client().call(StandardMethod.SPACES_REKEY, AbstractMethods.parameters("space", this.space.toString(), "epoch", next.epoch(), "access_key",
                        access.publicKey(), "admin_key", admin.publicKey(), "proof", proof), Boolean.class);
                this.addSecrets(next);
                if(chain && previous != null && previous.epoch() < next.epoch())
                {
                    UUID recordUuid = Uuids.generate();
                    byte[] key = SpaceCryptography.contentKey(this.space.spaceType(), this.nonce, next.epoch(), next.member());
                    this.putSealed(List.of(new SealedRecord(recordUuid, next.epoch(), RecordClass.LOG, SpaceCryptography.sealLink(key, this.space, next.epoch(),
                            recordUuid, previous), 0, 0)));
                }

                return next;
            }
            catch(SocialboxException e)
            {
                if(!owner || e.getError() != StandardError.CONFLICT || attempt >= MAX_RECOVERY)
                {
                    throw e;
                }

                next = new SpaceSecrets(next.epoch() + 1, next.member(), next.admin());
            }
        }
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

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void close()
    {
        if(this.anonymous != null)
        {
            this.anonymous.close();
        }
    }
}
