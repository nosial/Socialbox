package net.nosial.socialbox.server.integration.core;

import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.objects.spaces.SpaceKeySlot;
import net.nosial.socialbox.objects.spaces.SpaceKeys;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.util.List;
import java.util.UUID;

final class SpaceFixture
{
    final ChatAddress space;
    final byte[] nonce;
    SpaceSecrets secrets;
    byte[] ownerSecret;

    private SpaceFixture(ChatAddress space, byte[] nonce, SpaceSecrets secrets, byte[] ownerSecret)
    {
        this.space = space;
        this.nonce = nonce;
        this.secrets = secrets;
        this.ownerSecret = ownerSecret;
    }

    static SpaceFixture of(String domain)
    {
        byte[] nonce = Cryptography.randomBytes(SpaceCryptography.NONCE_LENGTH);
        SpaceSecrets secrets = new SpaceSecrets(1, SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret());
        String name = SpaceCryptography.name(SpaceType.CHAT, domain, nonce, access(nonce, secrets).publicKey(), admin(nonce, secrets).publicKey());
        return new SpaceFixture(new ChatAddress(name, domain), nonce, secrets, SpaceCryptography.generateSecret());
    }

    Boolean create(SocialboxClient client)
    {
        TypedKey access = access(this.nonce, this.secrets).publicKey();
        TypedKey admin = admin(this.nonce, this.secrets).publicKey();
        TypedKey owner = this.ownerKey().publicKey();
        return client.call(StandardMethod.SPACES_CREATE, AbstractMethods.parameters("space", this.space.toString(), "nonce", this.nonce, "access_key",
                access, "admin_key", admin, "owner_key", owner, "proof", this.proof(client, StandardMethod.SPACES_CREATE, SpaceCryptography.digestCreate(
                        this.nonce, access, admin, owner), true)), Boolean.class);
    }

    List<SealedRecord> put(SocialboxClient client, List<SealedRecord> records)
    {
        return this.put(client, records, this.proof(client, StandardMethod.SPACES_PUT_RECORDS, SpaceCryptography.digestPut(records), false));
    }

    List<SealedRecord> put(SocialboxClient client, List<SealedRecord> records, SpaceProof proof)
    {
        return List.of(client.call(StandardMethod.SPACES_PUT_RECORDS, AbstractMethods.parameters("space", this.space.toString(), "records", records,
                "proof", proof), SealedRecord[].class));
    }

    CursorPage<SealedRecord> get(SocialboxClient client, long after, int limit)
    {
        return client.call(StandardMethod.SPACES_GET_RECORDS, AbstractMethods.parameters("space", this.space.toString(), "after", after, "limit",
                limit, "proof", this.proof(client, StandardMethod.SPACES_GET_RECORDS, SpaceCryptography.digestGet(after, limit), false)), new TypeReference<>() {});
    }

    Integer purge(SocialboxClient client, List<UUID> recordUuids, boolean admin)
    {
        return client.call(StandardMethod.SPACES_DELETE_RECORDS, AbstractMethods.parameters("space", this.space.toString(), "record_uuids", recordUuids,
                "proof", this.proof(client, StandardMethod.SPACES_DELETE_RECORDS, SpaceCryptography.digestPurge(recordUuids), admin)), Integer.class);
    }

    Boolean delete(SocialboxClient client, SpaceProof proof)
    {
        return client.call(StandardMethod.SPACES_DELETE, AbstractMethods.parameters("space", this.space.toString(), "proof", proof), Boolean.class);
    }

    Boolean rekey(SocialboxClient client, SpaceSecrets next)
    {
        Boolean answer = this.rekey(client, next, true, Long.MAX_VALUE, this.slot());
        this.secrets = next;
        return answer;
    }

    Boolean rekey(SocialboxClient client, SpaceSecrets next, boolean admin, long seen, SpaceKeySlot slot)
    {
        UUID keysUuid = UUID.randomUUID();
        this.putKeys(client, keysUuid, next.epoch(), admin, List.of(slot));
        return this.rekey(client, next, keysUuid, seen);
    }

    Boolean putKeys(SocialboxClient client, UUID keysUuid, long epoch, boolean admin, List<SpaceKeySlot> slots)
    {
        return client.call(StandardMethod.SPACES_PUT_KEYS, AbstractMethods.parameters("space", this.space.toString(), "keys_uuid", keysUuid, "epoch", epoch,
                "base", epoch - 1, "slots", slots, "proof", this.proof(client, StandardMethod.SPACES_PUT_KEYS, SpaceCryptography.digestPutKeys(keysUuid,
                        epoch, epoch - 1, slots), admin)), Boolean.class);
    }

    Boolean rekey(SocialboxClient client, SpaceSecrets next, UUID keysUuid, long seen)
    {
        TypedKey access = access(this.nonce, next).publicKey();
        TypedKey admin = admin(this.nonce, next).publicKey();
        List<SealedRecord> records = List.of(new SealedRecord(UUID.randomUUID(), next.epoch(), RecordClass.LOG, Cryptography.randomBytes(256 +
                Cryptography.SEAL_OVERHEAD), 0, 0));
        return client.call(StandardMethod.SPACES_REKEY, AbstractMethods.parameters("space", this.space.toString(), "epoch", next.epoch(), "access_key", access,
                "admin_key", admin, "keys_uuid", keysUuid, "seen", seen, "records", records, "proof", this.proof(client, StandardMethod.SPACES_REKEY,
                        SpaceCryptography.digestRekey(next.epoch(), access, admin, keysUuid, seen, records), true)), Boolean.class);
    }

    SpaceKeys getKeys(SocialboxClient client, SpaceSecrets held, List<byte[]> tags)
    {
        SpaceProof proof = SpaceCryptography.prove(access(this.nonce, held), false, this.space, held.epoch(), client.getSessionInfo().sessionUuid(),
                StandardMethod.SPACES_GET_KEYS.getName(), SpaceCryptography.digestGetKeys(held.epoch(), tags));
        return client.call(StandardMethod.SPACES_GET_KEYS, AbstractMethods.parameters("space", this.space.toString(), "epoch", held.epoch(), "tags", tags,
                "proof", proof), SpaceKeys.class);
    }

    SpaceKeySlot slot()
    {
        return new SpaceKeySlot(Cryptography.randomBytes(SpaceKeySlot.TAG_LENGTH), Cryptography.randomBytes(Algorithm.X25519_MLKEM768.getOutputLength()),
                Cryptography.randomBytes(SpaceKeySlot.WRAPPED_LENGTH));
    }

    TypedKey accessKey(SpaceSecrets secrets)
    {
        return access(this.nonce, secrets).publicKey();
    }

    TypedKey adminKey(SpaceSecrets secrets)
    {
        return admin(this.nonce, secrets).publicKey();
    }

    Boolean setOwnerKey(SocialboxClient client, TypedKey next, SpaceProof proof)
    {
        return client.call(StandardMethod.SPACES_SET_OWNER_KEY, AbstractMethods.parameters("space", this.space.toString(), "owner_key", next, "proof",
                proof), Boolean.class);
    }

    Boolean setPolicy(SocialboxClient client, long cleanup, SpaceProof proof)
    {
        return client.call(StandardMethod.SPACES_SET_POLICY, AbstractMethods.parameters("space", this.space.toString(), "cleanup", cleanup, "proof",
                proof), Boolean.class);
    }

    SpaceProof proof(SocialboxClient client, StandardMethod method, byte[] digest, boolean admin)
    {
        SigningKeyPair key = admin ? admin(this.nonce, this.secrets) : access(this.nonce, this.secrets);
        return SpaceCryptography.prove(key, admin, this.space, this.secrets.epoch(), client.getSessionInfo().sessionUuid(), method.getName(), digest);
    }

    SpaceProof proofAt(SocialboxClient client, StandardMethod method, byte[] digest, long time)
    {
        return new SpaceProof(this.secrets.epoch(), false, time, access(this.nonce, this.secrets).sign(SpaceCryptography.proofInput(this.space,
                this.secrets.epoch(), client.getSessionInfo().sessionUuid(), method.getName(), digest, time)), false);
    }

    SpaceProof ownerProof(SocialboxClient client, StandardMethod method, byte[] digest)
    {
        return SpaceCryptography.proveOwner(this.ownerKey(), this.space, this.secrets.epoch(), client.getSessionInfo().sessionUuid(), method.getName(),
                digest);
    }

    SigningKeyPair ownerKey()
    {
        return SpaceCryptography.ownerKey(SpaceType.CHAT, this.nonce, this.ownerSecret);
    }

    SpaceSecrets next()
    {
        return new SpaceSecrets(this.secrets.epoch() + 1, SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret());
    }

    SealedRecord record()
    {
        return new SealedRecord(UUID.randomUUID(), this.secrets.epoch(), RecordClass.CONTENT, Cryptography.randomBytes(256 + Cryptography.SEAL_OVERHEAD),
                0, 0);
    }

    private static SigningKeyPair access(byte[] nonce, SpaceSecrets secrets)
    {
        return SpaceCryptography.accessKey(SpaceType.CHAT, nonce, secrets.epoch(), secrets.member());
    }

    private static SigningKeyPair admin(byte[] nonce, SpaceSecrets secrets)
    {
        return SpaceCryptography.adminKey(SpaceType.CHAT, nonce, secrets.epoch(), secrets.admin());
    }
}
