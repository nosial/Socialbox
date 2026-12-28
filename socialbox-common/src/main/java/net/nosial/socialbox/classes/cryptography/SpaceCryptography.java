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

package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.encoding.LpReader;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.spaces.SpaceKeySlot;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class SpaceCryptography
{
    public static final int SECRET_LENGTH = 32;
    public static final int NONCE_LENGTH = 16;
    public static final int EPOCH_KEYS_LENGTH = 8 + 32 + 32;

    /**
     * Generates a random secret.
     *
     * @return The secret.
     */
    public static byte[] generateSecret()
    {
        return Cryptography.randomBytes(SECRET_LENGTH);
    }

    /**
     * Derives an epoch's member access key.
     *
     * @param type The type of space.
     * @param nonce The space's creation nonce.
     * @param epoch The epoch.
     * @param memberSecret The member secret.
     * @return The key pair.
     */
    public static SigningKeyPair accessKey(SpaceType type, byte[] nonce, long epoch, byte[] memberSecret)
    {
        return Cryptography.signingKeyPairFromSeed(Cryptography.deriveKey(type.accessLabel(), context(nonce, epoch), memberSecret));
    }

    /**
     * Derives an epoch's administrator key.
     *
     * @param type The type of space.
     * @param nonce The space's creation nonce.
     * @param epoch The epoch.
     * @param adminSecret The administrator secret.
     * @return The key pair.
     */
    public static SigningKeyPair adminKey(SpaceType type, byte[] nonce, long epoch, byte[] adminSecret)
    {
        return Cryptography.signingKeyPairFromSeed(Cryptography.deriveKey(type.adminLabel(), context(nonce, epoch), adminSecret));
    }

    /**
     * Derives the owner key, which is not bound to an epoch.
     *
     * @param type The type of space.
     * @param nonce The space's creation nonce.
     * @param ownerSecret The owner secret.
     * @return The key pair.
     */
    public static SigningKeyPair ownerKey(SpaceType type, byte[] nonce, byte[] ownerSecret)
    {
        return Cryptography.signingKeyPairFromSeed(Cryptography.deriveKey(type.ownerLabel(), new LpWriter().lp(nonce).toByteArray(), ownerSecret));
    }

    /**
     * Derives an epoch's content key.
     *
     * @param type The type of space.
     * @param nonce The space's creation nonce.
     * @param epoch The epoch.
     * @param memberSecret The member secret.
     * @return The key.
     */
    public static byte[] contentKey(SpaceType type, byte[] nonce, long epoch, byte[] memberSecret)
    {
        return Cryptography.deriveKey(type.contentLabel(), context(nonce, epoch), memberSecret);
    }

    /**
     * Derives the key of one record. Members pick their nonces without knowing of each other, so each record is sealed
     * under a key of its own and two equal nonces harm nobody.
     *
     * @param type The type of space.
     * @param contentKey The epoch's content key.
     * @param recordUuid The record's identifier.
     * @return The key.
     */
    public static byte[] recordKey(SpaceType type, byte[] contentKey, UUID recordUuid)
    {
        return Cryptography.deriveKey(type.recordLabel(), new LpWriter().uuid(recordUuid).toByteArray(), contentKey);
    }

    /**
     * Derives an epoch's key for typing and call signals, which are never stored.
     *
     * @param type The type of space.
     * @param nonce The space's creation nonce.
     * @param secrets The epoch's secrets.
     * @return The key.
     */
    public static byte[] signalKey(SpaceType type, byte[] nonce, SpaceSecrets secrets)
    {
        return Cryptography.deriveKey(type.signalLabel(), context(nonce, secrets.epoch()), secrets.member());
    }

    /**
     * Returns the hash of a private space's log stream before its first record.
     *
     * @param space The space.
     * @return The hash.
     */
    public static byte[] streamStart(SpaceAddressInterface space)
    {
        return Cryptography.hash(LpWriter.label(DomainLabel.SPACE_STREAM).str(space.toString()).toByteArray());
    }

    /**
     * Returns the hash of a private space's log stream after one more record.
     *
     * @param previous The hash before it.
     * @param recordUuid The record.
     * @param sealedHash The hash of its sealed bytes.
     * @return The hash.
     */
    public static byte[] streamNext(byte[] previous, UUID recordUuid, byte[] sealedHash)
    {
        return Cryptography.hash(LpWriter.label(DomainLabel.SPACE_STREAM).lp(previous).uuid(recordUuid).lp(sealedHash).toByteArray());
    }

    /**
     * Returns the tag an account finds its slot of a rekey by. Only who holds the member secret of the epoch the rekey
     * started from can compute it.
     *
     * @param type The type of space.
     * @param nonce The space's creation nonce.
     * @param epoch The epoch the rekey starts.
     * @param base The member secret of the epoch the rekey starts from.
     * @param account The account.
     * @param generation The generation of the account's encryption key the slot is sealed to.
     * @return The tag.
     */
    public static byte[] slotTag(SpaceType type, byte[] nonce, long epoch, byte[] base, PeerAddress account, long generation)
    {
        byte[] key = Cryptography.deriveKey(type.slotLabel(), context(nonce, epoch), base);
        return Arrays.copyOf(Cryptography.hmac(key, LpWriter.label(type.slotLabel()).str(account.toString()).integer(generation).toByteArray()), SpaceKeySlot.TAG_LENGTH);
    }

    /**
     * Seals an epoch's secrets to one account. A slot has the same size with and without the administrator secret.
     *
     * @param space The space.
     * @param tag The slot's tag.
     * @param account The account.
     * @param encryptionKey The account's encryption key.
     * @param secrets The secrets, without the administrator secret for a plain member.
     * @return The slot.
     */
    public static SpaceKeySlot sealSlot(SpaceAddressInterface space, byte[] tag, PeerAddress account, TypedKey encryptionKey, SpaceSecrets secrets)
    {
        byte[] payload = new LpWriter().integer(secrets.epoch()).lp(secrets.member()).lp(secrets.admin() == null ? new byte[SECRET_LENGTH] : secrets.admin())
                .bool(secrets.admin() != null).toByteArray();
        SealedKey seal = SealCryptography.seal(space.spaceType().sealLabel(), slotContext(space, secrets.epoch(), tag), account, encryptionKey, payload);
        return new SpaceKeySlot(tag, seal.encapsulation(), seal.wrappedKey());
    }

    /**
     * Opens a slot. The secrets still have to be checked against the log ({@link #matches}).
     *
     * @param space The space.
     * @param epoch The epoch the slot is for.
     * @param slot The slot.
     * @param account The account.
     * @param encryptionKeyPair The account's encryption key pair of the generation the tag names.
     * @return The secrets.
     * @throws CryptographyException If it does not open or is malformed.
     */
    public static SpaceSecrets openSlot(SpaceAddressInterface space, long epoch, SpaceKeySlot slot, PeerAddress account, KeyExchangeKeyPair encryptionKeyPair)
    {
        byte[] payload = SealCryptography.unseal(space.spaceType().sealLabel(), slotContext(space, epoch, slot.tag()),
                new SealedKey(account, slot.encapsulation(), slot.wrappedKey()), encryptionKeyPair);
        try
        {
            LpReader reader = new LpReader(payload);
            long named = reader.integer();
            byte[] member = reader.lp();
            byte[] admin = reader.lp();
            boolean manages = reader.integer() == 1;
            if(reader.hasRemaining() || named != epoch || member.length != SECRET_LENGTH || admin.length != SECRET_LENGTH)
            {
                throw new CryptographyException("Malformed key slot");
            }

            return new SpaceSecrets(epoch, member, manages ? admin : null);
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed key slot", e);
        }
    }

    /**
     * Seals a secret to the one account a log entry gives it to, beside the entry in its record. A new manager of the
     * members gets the epoch's administrator secret and a new owner the owner secret.
     *
     * @param space The space.
     * @param epoch The epoch of the record.
     * @param recordUuid The record's identifier.
     * @param account The account.
     * @param encryptionKey The account's encryption key.
     * @param secret The secret.
     * @return The sealed secret.
     */
    public static SealedKey sealBeside(SpaceAddressInterface space, long epoch, UUID recordUuid, PeerAddress account, TypedKey encryptionKey, byte[] secret)
    {
        return SealCryptography.seal(space.spaceType().sealLabel(), besideContext(space, epoch, recordUuid), account, encryptionKey, secret);
    }

    /**
     * Opens a secret sealed beside a log entry.
     *
     * @param space The space.
     * @param epoch The epoch of the record.
     * @param recordUuid The record's identifier.
     * @param sealed The sealed secret.
     * @param encryptionKeyPair The recipient's encryption key pair.
     * @return The secret.
     * @throws CryptographyException If it does not open or is no secret.
     */
    public static byte[] openBeside(SpaceAddressInterface space, long epoch, UUID recordUuid, SealedKey sealed, KeyExchangeKeyPair encryptionKeyPair)
    {
        byte[] secret = SealCryptography.unseal(space.spaceType().sealLabel(), besideContext(space, epoch, recordUuid), sealed, encryptionKeyPair);
        if(secret.length != SECRET_LENGTH)
        {
            throw new CryptographyException("Malformed secret beside an entry");
        }

        return secret;
    }

    /**
     * Returns the digest of a {@code spacesPutKeys} call.
     *
     * @param keysUuid The set the slots belong to.
     * @param epoch The epoch they are for.
     * @param base The epoch their tags derive from.
     * @param slots The slots.
     * @return The digest.
     */
    public static byte[] digestPutKeys(UUID keysUuid, long epoch, long base, List<SpaceKeySlot> slots)
    {
        LpWriter writer = new LpWriter().uuid(keysUuid).integer(epoch).integer(base).integer(slots.size());
        slots.forEach(slot -> writer.lp(slot.tag()).lp(slot.encapsulation()).lp(slot.wrappedKey()));
        return digest(writer);
    }

    /**
     * Returns the digest of a {@code spacesGetKeys} call.
     *
     * @param epoch The epoch the caller holds.
     * @param tags The tags asked for.
     * @return The digest.
     */
    public static byte[] digestGetKeys(long epoch, List<byte[]> tags)
    {
        LpWriter writer = new LpWriter().integer(epoch).integer(tags.size());
        tags.forEach(writer::lp);
        return digest(writer);
    }

    /**
     * Returns what a slot is bound to.
     */
    private static byte[] slotContext(SpaceAddressInterface space, long epoch, byte[] tag)
    {
        return new LpWriter().str(space.toString()).integer(epoch).lp(tag).toByteArray();
    }

    /**
     * Returns what a secret beside a log entry is bound to.
     */
    private static byte[] besideContext(SpaceAddressInterface space, long epoch, UUID recordUuid)
    {
        return new LpWriter().str(space.toString()).integer(epoch).uuid(recordUuid).toByteArray();
    }

    /**
     * Derives a private space's name from its creation nonce and first keys.
     *
     * @param type The type of space.
     * @param domain The origin's domain.
     * @param nonce The creation nonce.
     * @param accessKey The first epoch's access key.
     * @param adminKey The first epoch's administrator key.
     * @return The name, 64 hexadecimal digits.
     */
    public static String name(SpaceType type, String domain, byte[] nonce, TypedKey accessKey, TypedKey adminKey)
    {
        return Cryptography.hashHex(LpWriter.label(type.nameLabel()).str(domain).lp(nonce).key(accessKey).key(adminKey).toByteArray());
    }

    /**
     * Builds the bytes an access proof signs.
     *
     * @param space The space.
     * @param epoch The epoch of the key.
     * @param session The session the proof is for.
     * @param method The RPC method.
     * @param digest The digest of the call's arguments.
     * @param time When the proof was made (ms).
     * @return The signing input.
     */
    public static byte[] proofInput(SpaceAddressInterface space, long epoch, UUID session, String method, byte[] digest, long time)
    {
        return LpWriter.label(space.spaceType().accessLabel()).str(space.toString()).integer(epoch).uuid(session).str(method).lp(digest).integer(time).toByteArray();
    }

    /**
     * Makes an access proof for one call with an epoch's access or administrator key.
     *
     * @param key The key.
     * @param admin Whether the key is the administrator key.
     * @param space The space.
     * @param epoch The epoch.
     * @param session The calling session.
     * @param method The RPC method.
     * @param digest The digest of the call's arguments.
     * @return The proof.
     */
    public static SpaceProof prove(SigningKeyPair key, boolean admin, SpaceAddressInterface space, long epoch, UUID session, String method, byte[] digest)
    {
        long time = System.currentTimeMillis();
        return new SpaceProof(epoch, admin, time, key.sign(proofInput(space, epoch, session, method, digest, time)), false);
    }

    /**
     * Makes an access proof for one call with the owner key.
     *
     * @param ownerKey The owner key.
     * @param space The space.
     * @param epoch The epoch the owner knows.
     * @param session The calling session.
     * @param method The RPC method.
     * @param digest The digest of the call's arguments.
     * @return The proof.
     */
    public static SpaceProof proveOwner(SigningKeyPair ownerKey, SpaceAddressInterface space, long epoch, UUID session, String method, byte[] digest)
    {
        long time = System.currentTimeMillis();
        return new SpaceProof(epoch, false, time, ownerKey.sign(proofInput(space, epoch, session, method, digest, time)), true);
    }

    /**
     * Returns what the revocation of a compromised session names a space's log head by. The account log is public, so it
     * tells nobody which space is meant who does not know the space's address and log.
     *
     * @param space The space.
     * @param seq The head's seq.
     * @param hash The head's hash.
     * @return The name, a hash.
     */
    public static byte[] logHead(SpaceAddressInterface space, long seq, byte[] hash)
    {
        return Cryptography.hash(LpWriter.label(DomainLabel.SPACE_HEAD).str(space.toString()).integer(seq).lp(hash).toByteArray());
    }

    /**
     * Returns the digest of a call's arguments, written by the caller in the order the method defines.
     *
     * @param arguments The arguments.
     * @return The digest.
     */
    public static byte[] digest(LpWriter arguments)
    {
        return Cryptography.hash(arguments.toByteArray());
    }

    /**
     * Returns the digest of a spacesCreate call.
     *
     * @param nonce The creation nonce.
     * @param accessKey The first access key.
     * @param adminKey The first administrator key.
     * @param ownerKey The owner key.
     * @return The digest.
     */
    public static byte[] digestCreate(byte[] nonce, TypedKey accessKey, TypedKey adminKey, TypedKey ownerKey)
    {
        return digest(new LpWriter().lp(nonce).key(accessKey).key(adminKey).key(ownerKey));
    }

    /**
     * Returns the digest of a {@code spacesSetPolicy} call: {@code int(cleanup) || uuid(picture_uuid) ||
     * bool(picture sent) [|| lp(hash)]} (an empty uuid for no picture), with the hash of the sealed picture.
     *
     * @param cleanup The Auto Cleanup, in milliseconds, 0 for none.
     * @param pictureUuid The space's picture, null for none.
     * @param picture The sealed picture when it is a new one, null otherwise.
     * @return The digest.
     */
    public static byte[] digestPolicy(long cleanup, UUID pictureUuid, byte[] picture)
    {
        LpWriter writer = new LpWriter().integer(cleanup).uuid(pictureUuid).bool(picture != null);
        return digest(picture == null ? writer : writer.lp(Cryptography.hash(picture)));
    }

    /**
     * Returns the digest of a {@code spacesDelete} call.
     *
     * @param space The space deleted.
     * @return The digest.
     */
    public static byte[] digestDelete(String space)
    {
        return digest(new LpWriter().str(space));
    }

    /**
     * Returns the digest of a {@code spacesSetOwnerKey} call.
     *
     * @param ownerKey The new owner key.
     * @return The digest.
     */
    public static byte[] digestSetOwnerKey(TypedKey ownerKey)
    {
        return digest(new LpWriter().key(ownerKey));
    }

    /**
     * Returns the digest of a spacesPutRecords call: every record's identifier, epoch, class,
     * the hash of its bytes and the files it declares.
     *
     * @param records The records.
     * @return The digest.
     */
    public static byte[] digestPut(List<SealedRecord> records)
    {
        LpWriter writer = new LpWriter().integer(records.size());
        for(SealedRecord record : records)
        {
            writer.uuid(record.recordUuid()).integer(record.epoch()).str((record.recordClass() == null ? RecordClass.CONTENT : record.recordClass()).getName()).lp(Cryptography.hash(record.sealed())).integer(record.files().size());
            record.files().forEach(writer::uuid);
        }

        return digest(writer);
    }

    /**
     * Returns the digest of a spacesGetRecords call.
     *
     * @param after The cursor.
     * @param limit The page size, 0 for the server's.
     * @return The digest.
     */
    public static byte[] digestGet(long after, int limit)
    {
        return digest(new LpWriter().integer(after).integer(limit));
    }

    /**
     * Returns the digest of a spacesRekey call.
     *
     * @param epoch The new epoch.
     * @param accessKey The new access key.
     * @param adminKey The new administrator key.
     * @param keysUuid The set of key slots the rekey takes.
     * @param seen The position up to which the caller read the space.
     * @param records The records stored with it.
     * @return The digest.
     */
    public static byte[] digestRekey(long epoch, TypedKey accessKey, TypedKey adminKey, UUID keysUuid, long seen, List<SealedRecord> records)
    {
        return digest(new LpWriter().integer(epoch).key(accessKey).key(adminKey).uuid(keysUuid).integer(seen).lp(digestPut(records)));
    }

    /**
     * Builds the commitment a private space's {@code create} or {@code rekey} log entry makes to the public keys of the
     * epoch it starts. Members take secrets only when they derive to the keys the signed log names, whoever sent them.
     *
     * @param epoch The epoch.
     * @param accessKey The epoch's access key.
     * @param adminKey The epoch's administrator key.
     * @return The commitment.
     */
    public static byte[] epochKeys(long epoch, TypedKey accessKey, TypedKey adminKey)
    {
        return ByteBuffer.allocate(EPOCH_KEYS_LENGTH).putLong(epoch).put(keyHash(accessKey)).put(keyHash(adminKey)).array();
    }

    /**
     * Builds the commitment to the epoch of a member's full secrets (member and administrator).
     *
     * @param type The type of space.
     * @param nonce The creation nonce.
     * @param secrets The secrets, with the administrator secret.
     * @return The commitment.
     */
    public static byte[] epochKeys(SpaceType type, byte[] nonce, SpaceSecrets secrets)
    {
        return epochKeys(secrets.epoch(), accessKey(type, nonce, secrets.epoch(), secrets.member()).publicKey(),
                adminKey(type, nonce, secrets.epoch(), secrets.admin()).publicKey());
    }

    /**
     * Returns the epoch a commitment names.
     *
     * @param epochKeys The commitment.
     * @return The epoch, -1 if malformed.
     */
    public static long epochOf(byte[] epochKeys)
    {
        return epochKeys == null || epochKeys.length != EPOCH_KEYS_LENGTH ? -1 : ByteBuffer.wrap(epochKeys).getLong();
    }

    /**
     * Returns whether secrets derive to the keys a commitment names: the member secret to its access key, and the
     * administrator secret, when present, to its administrator key.
     *
     * @param type The type of space.
     * @param nonce The creation nonce.
     * @param secrets The secrets.
     * @param epochKeys The commitment, null if the log names none.
     * @return True if they match.
     */
    public static boolean matches(SpaceType type, byte[] nonce, SpaceSecrets secrets, byte[] epochKeys)
    {
        if(secrets == null || secrets.member() == null || epochOf(epochKeys) != secrets.epoch())
        {
            return false;
        }

        byte[] access = keyHash(accessKey(type, nonce, secrets.epoch(), secrets.member()).publicKey());
        if(!MessageDigest.isEqual(access, Arrays.copyOfRange(epochKeys, 8, 40)))
        {
            return false;
        }

        return secrets.admin() == null || MessageDigest.isEqual(keyHash(adminKey(type, nonce, secrets.epoch(), secrets.admin()).publicKey()),
                Arrays.copyOfRange(epochKeys, 40, EPOCH_KEYS_LENGTH));
    }

    /**
     * Generates a hash for the given TypedKey.
     *
     * @param key the TypedKey object to be hashed
     * @return a byte array representing the hash of the provided key
     */
    private static byte[] keyHash(TypedKey key)
    {
        return Cryptography.hash(new LpWriter().key(key).toByteArray());
    }

    /**
     * Returns the digest of a spacesDeleteRecords call.
     *
     * @param recordUuids The records.
     * @return The digest.
     */
    public static byte[] digestPurge(List<UUID> recordUuids)
    {
        LpWriter writer = new LpWriter().integer(recordUuids.size());
        recordUuids.forEach(writer::uuid);
        return digest(writer);
    }

    /**
     * Returns the digest of a call naming nothing but the space, such as a files call on its container or a live
     * subscription.
     *
     * @param value What the call names (the container, or the space).
     * @return The digest.
     */
    public static byte[] digestContainer(String value)
    {
        return digest(new LpWriter().str(value));
    }

    /**
     * Seals a record's encoded plaintext, padded.
     *
     * @param contentKey The epoch's content key.
     * @param space The space.
     * @param epoch The epoch.
     * @param recordUuid The record's identifier.
     * @param plaintext The encoded record.
     * @return The sealed record.
     */
    public static byte[] seal(byte[] contentKey, SpaceAddressInterface space, long epoch, UUID recordUuid, byte[] plaintext)
    {
        return Cryptography.seal(recordKey(space.spaceType(), contentKey, recordUuid), SyncCryptography.pad(plaintext), recordAad(space, epoch, recordUuid));
    }

    /**
     * Opens a sealed record.
     *
     * @param contentKey The epoch's content key.
     * @param space The space.
     * @param epoch The epoch.
     * @param recordUuid The record's identifier.
     * @param sealed The sealed record.
     * @return The encoded record.
     */
    public static byte[] open(byte[] contentKey, SpaceAddressInterface space, long epoch, UUID recordUuid, byte[] sealed)
    {
        return SyncCryptography.unpad(Cryptography.unseal(recordKey(space.spaceType(), contentKey, recordUuid), sealed, recordAad(space, epoch, recordUuid)));
    }

    /**
     * Seals an epoch chain link: the previous epoch's member secret, sealed under the next epoch's content key, so
     * members of a space whose history is shared unwind every earlier epoch from the current secret instead of being
     * handed all of them.
     *
     * @param contentKey The new epoch's content key.
     * @param space The space.
     * @param epoch The new epoch.
     * @param recordUuid The link's record id.
     * @param previous The previous epoch's secrets (only the member secret is sealed).
     * @return The sealed link.
     */
    public static byte[] sealLink(byte[] contentKey, SpaceAddressInterface space, long epoch, UUID recordUuid, SpaceSecrets previous)
    {
        byte[] payload = new LpWriter().integer(previous.epoch()).lp(previous.member()).toByteArray();
        return Cryptography.seal(recordKey(space.spaceType(), contentKey, recordUuid), SyncCryptography.pad(payload), linkAad(space, epoch, recordUuid));
    }

    /**
     * Opens an epoch chain link.
     *
     * @param contentKey The link's epoch content key.
     * @param space The space.
     * @param epoch The link's epoch.
     * @param recordUuid The link's record id.
     * @param sealed The sealed link.
     * @return The previous epoch's secrets (member secret only).
     * @throws SocialboxException If it is not a link of this space and epoch.
     */
    public static SpaceSecrets openLink(byte[] contentKey, SpaceAddressInterface space, long epoch, UUID recordUuid, byte[] sealed)
    {
        byte[] payload = SyncCryptography.unpad(Cryptography.unseal(recordKey(space.spaceType(), contentKey, recordUuid), sealed, linkAad(space, epoch, recordUuid)));
        try
        {
            LpReader reader = new LpReader(payload);
            long previous = reader.integer();
            byte[] member = reader.lp();
            if(reader.hasRemaining() || previous < 1 || previous >= epoch || member.length != SECRET_LENGTH)
            {
                throw new CryptographyException("Malformed epoch link");
            }

            return new SpaceSecrets(previous, member, null);
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed epoch link", e);
        }
    }

    /**
     * Returns the associated data of an epoch link.
     */
    private static byte[] linkAad(SpaceAddressInterface space, long epoch, UUID recordUuid)
    {
        return LpWriter.label(DomainLabel.EPOCH_CHAIN).str(space.toString()).integer(epoch).uuid(recordUuid).toByteArray();
    }

    /**
     * Builds the context keys of an epoch derive with.
     */
    private static byte[] context(byte[] nonce, long epoch)
    {
        return new LpWriter().lp(nonce).integer(epoch).toByteArray();
    }

    /**
     * Builds the additional data a record is sealed with.
     */
    private static byte[] recordAad(SpaceAddressInterface space, long epoch, UUID recordUuid)
    {
        return LpWriter.label(space.spaceType().contentLabel()).str(space.toString()).integer(epoch).uuid(recordUuid).toByteArray();
    }
}
