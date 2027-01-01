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

package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.enums.Encoding;

import net.nosial.socialbox.classes.encoding.Codec;

import net.nosial.socialbox.server.classes.Spaces;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.management.ManagementSpaceInfo;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.spaces.SpaceKeySlot;
import net.nosial.socialbox.objects.spaces.SpaceKeys;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.ContainerRefs;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.SpaceIds;
import net.nosial.socialbox.server.classes.SpaceReads;
import java.sql.SQLException;
import java.sql.ResultSet;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.enums.DatabaseTable;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.SessionRow;

import java.time.Duration;
import java.util.function.ToLongFunction;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class PrivateSpaceManager
{
    private static final String ERROR_ACCESS = "The access proof is missing, stale, replayed elsewhere or not made with the space's current key";
    private static final String ERROR_NOT_FOUND = "No such space";
    private static final Cache<String, Keys> KEYS = Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(Duration.ofMinutes(10)).build();
    private static final ToLongFunction<SealedRecord> RECORD_BYTES = record -> 128L + record.sealed().length;
    private static final String CLEANUP_CURSOR = "space_cleanup_cursor";
    private static final long DAY = 24L * 3600 * 1000;
    private static final int CLEANUP_BATCH = 1000;
    private static final int TAIL = 128;
    static final int NETWORK_SHARES = 2;

    /**
     * Creates a private space. Its name must be derived from its nonce and first keys, so nobody can take a name made
     * for other keys.
     *
     * @param session The calling session.
     * @param space The space.
     * @param nonce The creation nonce.
     * @param accessKey The first access key.
     * @param adminKey The first administrator key.
     * @param ownerKey The owner key.
     * @param proof A proof made with the administrator key of epoch 1.
     */
    public static void create(SessionRow session, SpaceAddressInterface space, byte[] nonce, TypedKey accessKey, TypedKey adminKey, TypedKey ownerKey,
                              SpaceProof proof)
    {
        if(!space.isPrivate() || !space.domain().equals(ServerIdentity.getDomain()) || nonce == null || nonce.length != SpaceCryptography.NONCE_LENGTH ||
                !accessKey.isAlgorithm(Algorithm.ML_DSA_65) || !adminKey.isAlgorithm(Algorithm.ML_DSA_65) || ownerKey == null ||
                !ownerKey.isAlgorithm(Algorithm.ML_DSA_65) ||
                !space.name().equals(SpaceCryptography.name(space.spaceType(), space.domain(), nonce, accessKey, adminKey)))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The name is not derived from this nonce and these keys");
        }

        verify(new Keys(1, accessKey, adminKey, ownerKey, 0, false), space, session, "spacesCreate", SpaceCryptography.digestCreate(nonce, accessKey, adminKey,
                ownerKey), proof, true);
        long now = System.currentTimeMillis();
        DatabaseConnection.transaction(() ->
        {
            int inserted = DatabaseConnection.update("""
                    INSERT IGNORE INTO spaces (id, address, type, nonce, epoch, owner_key, created)
                    VALUES (NEXT VALUE FOR space_ids, ?, ?, ?, 1, ?, ?)
                    """, space, space.spaceType().name().toLowerCase(Locale.ROOT), nonce, ownerKey, now);
            if(inserted == 0)
            {
                throw new SocialboxException(StandardError.CONFLICT, "The space exists");
            }

            DatabaseConnection.update("INSERT INTO space_epochs (space_id, epoch, access_key, admin_key, created) VALUES (?, 1, ?, ?, ?)", id(space), accessKey,
                    adminKey, now);
        });
    }

    /**
     * Returns whether a private space exists.
     *
     * @param space The space.
     * @return True if it exists.
     */
    public static boolean exists(SpaceAddressInterface space)
    {
        return space.isPrivate() && KEYS.get(space.toString(), key -> loadKeys(space)) != null;
    }

    /**
     * Returns whether a files call on a private space's container carries a valid access proof.
     *
     * @param session The calling session.
     * @param space The space.
     * @param container The container.
     * @param method The files method the proof is for.
     * @param proof The encoded proof, may be null.
     * @return True if the proof holds.
     */
    public static boolean hasContainerAccess(SessionRow session, SpaceAddressInterface space, String container, String method, byte[] proof)
    {
        if(proof == null)
        {
            return false;
        }

        try
        {
            requireAccess(session, space, method, SpaceCryptography.digestContainer(container), Codec.decode(Encoding.MSGPACK, proof, SpaceProof.class),
                    false);
            return true;
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return false;
        }
    }

    /**
     * Checks an access proof for a call.
     *
     * @param session The calling session.
     * @param space The space.
     * @param method The method.
     * @param digest The digest of the call's arguments.
     * @param proof The proof.
     * @param admin Whether the call needs the administrator key (or the owner key).
     * @throws SocialboxException With NOT_FOUND or ACCESS_INVALID (CHAT_* for chats).
     */
    public static void requireAccess(SessionRow session, SpaceAddressInterface space, String method, byte[] digest, SpaceProof proof, boolean admin)
    {
        verify(keys(space), space, session, method, digest, proof, admin);
    }

    /**
     * Checks a proof made with the space's owner key.
     *
     * @param session The calling session.
     * @param space The space.
     * @param method The method.
     * @param digest The digest of the call's arguments.
     * @param proof The proof.
     * @return The owner key the proof was checked with.
     * @throws SocialboxException With NOT_FOUND or ACCESS_INVALID (CHAT_* for chats).
     */
    public static TypedKey requireOwner(SessionRow session, SpaceAddressInterface space, String method, byte[] digest, SpaceProof proof)
    {
        if(proof == null || !proof.owner())
        {
            throw new SocialboxException(StandardError.ACCESS_INVALID, ERROR_ACCESS);
        }

        Keys keys = keys(space);
        verify(keys, space, session, method, digest, proof, true);
        return keys.ownerKey();
    }

    /**
     * Replaces the owner key when the space is handed on. The new owner proves the current owner key it received and
     * registers its own.
     *
     * @param space The space.
     * @param previous The owner key the proof was checked with.
     * @param ownerKey The new owner key.
     */
    public static void setOwnerKey(SpaceAddressInterface space, TypedKey previous, TypedKey ownerKey)
    {
        requireLive(space);
        if(ownerKey == null || !ownerKey.isAlgorithm(Algorithm.ML_DSA_65))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Space keys are ml-dsa-65 keys");
        }

        int updated = DatabaseConnection.update("UPDATE spaces SET owner_key=? WHERE address=? AND owner_key=?", ownerKey, space, previous);
        KEYS.invalidate(space.toString());
        if(updated == 0)
        {
            throw new SocialboxException(StandardError.CONFLICT, "The owner key changed meanwhile");
        }
    }

    /**
     * Sets a space's Auto Cleanup and its picture. Content records older than the cleanup are removed by maintenance.
     *
     * @param space The space.
     * @param cleanup The cleanup (ms), 0 for none; otherwise at least {@code cleanup_min}.
     * @param pictureUuid The space's picture, null for none.
     * @param picture The sealed picture, null when the space has it already.
     * @throws SocialboxException With PICTURE_INVALID if the picture is new and missing, or has no sealed picture's shape.
     */
    public static void setPolicy(SpaceAddressInterface space, long cleanup, UUID pictureUuid, byte[] picture)
    {
        Spaces.requireCleanup(cleanup);
        if(pictureUuid == null && picture != null)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The picture has no identifier");
        }

        ContainerRefs.locked(space.container(), () ->
        {
            requireLive(space);
            DatabaseConnection.update("UPDATE spaces SET cleanup=? WHERE address=?", cleanup, space);
            if(pictureUuid == null)
            {
                PictureManager.clear(space.toString());
            }
            else if(!PictureManager.isCurrent(space.toString(), pictureUuid, null))
            {
                if(picture == null)
                {
                    throw PictureManager.refusal(PictureProblem.HASH);
                }

                PictureManager.setSealed(space.toString(), pictureUuid, picture);
            }

            return true;
        });
    }

    /**
     * Applies the private spaces' Auto Cleanup. Content records older than a space's cleanup are removed, with the
     * files only they declared. Governance records stay.
     *
     * @return The records removed.
     */
    public static int cleanup()
    {
        long now = System.currentTimeMillis();
        List<Object[]> spaces = Spaces.nextCleanupBatch(CLEANUP_CURSOR, CLEANUP_BATCH, after -> DatabaseConnection.query("""
                SELECT address, cleanup, type
                FROM spaces
                WHERE cleanup>0 AND address>?
                ORDER BY address LIMIT ?
                """, resultSet -> new Object[]{
                        resultSet.getString("address"), resultSet.getLong("cleanup"), resultSet.getString("type")}, after, CLEANUP_BATCH), row -> (String) row[0]);
        int removed = 0;
        for(Object[] space : spaces)
        {
            String address = (String) space[0];
            long cutoff = now - (Long) space[1];
            removed += DatabaseConnection.withRowLock(DatabaseTable.SPACES, "address", address, () ->
            {
                long[] size = {0};
                List<UUID> records = DatabaseConnection.query("""
                        SELECT record_uuid, LENGTH(sealed) AS size
                        FROM space_records
                        WHERE space_id=? AND class='content' AND created>0 AND created<?
                        ORDER BY modseq LIMIT 5000
                        """, resultSet ->
                {
                    size[0] += resultSet.getLong("size");
                    return DatabaseConnection.uuid(resultSet, "record_uuid");
                }, id(address), cutoff);
                return records.isEmpty() ? 0 : removeRecords(address, records, size[0]);
            });
        }

        for(String address : DatabaseConnection.query("""
                SELECT DISTINCT s.address
                FROM spaces s
                JOIN files f ON f.container=s.address
                WHERE s.deleted>0 AND f.status=?
                LIMIT 100
                """, resultSet -> resultSet.getString("address"), FileStatus.COMPLETE.getName()))
        {
            removeFiles(address);
        }

        return removed;
    }

    /**
     * Charges a network's daily budget of a private space. It is kept in memory only, since it is nobody's business who
     * writes where.
     *
     * @param space The space.
     * @param network The network, null for one that is exempt.
     * @param bytes How much it writes.
     * @param share How much it may write in a day.
     * @throws SocialboxException With RATE_LIMITED if it wrote its share.
     */
    static void chargeNetwork(SpaceAddressInterface space, String network, long bytes, long share)
    {
        if(network != null)
        {
            RateLimiter.acquire("spaces/writers/" + space + "/" + network, (int) Math.clamp(share / 1024, 1, Integer.MAX_VALUE), (int) (DAY / 1000),
                    (int) Math.min(Integer.MAX_VALUE, (bytes + 1023) / 1024));
        }
    }

    /**
     * Appends sealed records, in the current epoch.
     *
     * @param space The space.
     * @param records The records.
     * @param writer The session storing them.
     * @param network The network they came from as budgets count it, null for one that is exempt.
     * @return The stored records with their positions.
     */
    public static List<SealedRecord> put(SpaceAddressInterface space, List<SealedRecord> records, UUID writer, String network)
    {
        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        Keys keys = requireLive(space);
        long total = requireRecords(records, keys.epoch());
        return DatabaseConnection.withRowLock(DatabaseTable.SPACES, "address", space.toString(), () ->
        {
            Long[] state = DatabaseConnection.queryOne("SELECT modseq, bytes, epoch, deleted FROM spaces WHERE address=?", resultSet ->
                    new Long[]{resultSet.getLong("modseq"), resultSet.getLong("bytes"), resultSet.getLong("epoch"), resultSet.getLong("deleted")}, space);
            if(state[3] > 0)
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "The space was deleted");
            }

            if(state[2] != keys.epoch())
            {
                throw new SocialboxException(StandardError.CONFLICT, "The space moved to a new epoch");
            }

            long limit = limits.get(privateBytesLimit(space));
            if(total > limit)
            {
                throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The records are larger than the space may hold");
            }

            // Records name no member, so one writer session fills at most its share of the space a day
            long share = limit / 100 * limits.get(ServerLimit.SPACES_MAX_WRITER_SHARE);
            long written = DatabaseConnection.count("SELECT COALESCE(SUM(LENGTH(sealed)), 0) FROM space_records WHERE space_id=? AND writer=? AND created>?",
                    id(space), writer, System.currentTimeMillis() - DAY);
            if(written + total > share)
            {
                throw new SocialboxException(StandardError.RATE_LIMITED, "This session wrote its share of the space today",
                        Map.of(SocialboxException.RETRY_AFTER, 3600));
            }

            chargeNetwork(space, network, total, share * NETWORK_SHARES);

            if(state[1] + total > limit)
            {
                state[1] -= makeRoom(space, state[1] + total - limit * 9 / 10);
                if(state[1] + total > limit)
                {
                    throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The space is full of records that are kept");
                }
            }

            return store(space, records, state[0], writer);
        });
    }

    /**
     * Checks the shape of records submitted for an epoch.
     *
     * @param records The records.
     * @param epoch The epoch.
     * @return Their sealed bytes.
     */
    private static long requireRecords(List<SealedRecord> records, long epoch)
    {
        Set<String> seen = new HashSet<>();
        long bytes = 0;
        for(SealedRecord record : records)
        {
            if(!Uuids.isValid(record.recordUuid()) || record.epoch() != epoch || record.sealed() == null ||
                    (record.recordClass() != null && record.recordClass() != RecordClass.CONTENT && record.recordClass() != RecordClass.LOG) ||
                    !SyncCryptography.isWellFormedSealedValue(record.sealed().length, ProtocolConstant.MAX_CONTENT_SIZE.getInt()) ||
                    record.files().size() > SealedRecord.MAX_FILES || (record.recordClass() == RecordClass.LOG && !record.files().isEmpty()) ||
                    !seen.add(String.valueOf(record.recordUuid())))
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Records are padded sealed values of the current epoch, and only content declares files");
            }

            bytes += record.sealed().length;
        }

        return bytes;
    }

    /**
     * Stores checked records after a position. Runs inside the space's lock.
     *
     * @param space The space.
     * @param records The records.
     * @param modseq The space's newest position.
     * @param writer The session storing them.
     * @return The stored records with their positions.
     */
    private static List<SealedRecord> store(SpaceAddressInterface space, List<SealedRecord> records, long modseq, UUID writer)
    {
        long added = 0;
        List<SealedRecord> stored = new ArrayList<>();
        long now = System.currentTimeMillis();
        for(SealedRecord record : records)
        {
            RecordClass recordClass = record.recordClass() == RecordClass.LOG ? RecordClass.LOG : RecordClass.CONTENT;
            int inserted = DatabaseConnection.update("""
                    INSERT IGNORE INTO space_records (space_id, record_uuid, epoch, class, created, sealed, modseq, writer)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, id(space), record.recordUuid(), record.epoch(), recordClass.getName(), now, record.sealed(), modseq + 1, writer);
            if(inserted > 0)
            {
                ContainerRefs.attach(space.container(), record.recordUuid(), record.files(), null);
                modseq++;
                added += record.sealed().length;
                stored.add(new SealedRecord(record.recordUuid(), record.epoch(), recordClass, null, modseq, now));
            }
        }

        DatabaseConnection.update("UPDATE spaces SET modseq=?, bytes=GREATEST(0, bytes+?) WHERE address=?", modseq, added, space);
        UpdateHub.changedAfterCommit(space.toString());
        return stored;
    }

    /**
     * Stores key slots for an epoch that is still to come.
     *
     * @param space The space.
     * @param keysUuid The set they belong to.
     * @param epoch The epoch, the next one.
     * @param base The epoch whose member secret their tags derive from.
     * @param slots The slots.
     * @throws SocialboxException With CONFLICT if the epoch is not the next one, LIMIT_EXCEEDED if the space has no room for them.
     */
    public static void putKeys(SpaceAddressInterface space, UUID keysUuid, long epoch, long base, List<SpaceKeySlot> slots)
    {
        if(!Uuids.isValid(keysUuid) || slots.isEmpty() || base < 1 || base >= epoch || !slots.stream().allMatch(SpaceKeySlot::isWellFormed))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Key slots have a set, a base before their epoch and one size");
        }

        requireLive(space);
        DatabaseConnection.withRowLock(DatabaseTable.SPACES, "address", space.toString(), () ->
        {
            Long[] state = DatabaseConnection.queryOne("SELECT epoch, bytes FROM spaces WHERE address=?",
                    resultSet -> new Long[]{resultSet.getLong("epoch"), resultSet.getLong("bytes")}, space);
            requireNext(epoch, state[0]);
            long total = (long) slots.size() * SpaceKeySlot.size();
            long limit = Configuration.getLimitsConfiguration().get(privateBytesLimit(space));
            if(state[1] + total > limit && state[1] - makeRoom(space, state[1] + total - limit * 9 / 10) + total > limit)
            {
                throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The space is full of records that are kept");
            }

            long now = System.currentTimeMillis();
            int added = 0;
            for(SpaceKeySlot slot : slots)
            {
                added += DatabaseConnection.update("""
                        INSERT IGNORE INTO space_slots (space_id, epoch, keys_uuid, tag, encapsulation, wrapped_key, base, created)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """, id(space), epoch, keysUuid, slot.tag(), slot.encapsulation(), slot.wrappedKey(), base, now);
            }

            DatabaseConnection.update("UPDATE spaces SET bytes=bytes+? WHERE address=?", (long) added * SpaceKeySlot.size(), space);
            return null;
        });
    }

    /**
     * Returns the slots of the first epoch after one that have a tag of a member.
     *
     * @param session The calling session.
     * @param space The space.
     * @param epoch The epoch the member holds.
     * @param tags The tags.
     * @param proof The proof, made with the access key of that epoch.
     * @return The slots, or what the member needs to compute its tags again.
     * @throws SocialboxException With ACCESS_INVALID if the proof does not hold.
     */
    public static SpaceKeys getKeys(SessionRow session, SpaceAddressInterface space, long epoch, List<byte[]> tags, SpaceProof proof)
    {
        Keys current = keys(space);
        long spaceId = id(space);
        TypedKey access = DatabaseConnection.queryOne("SELECT access_key FROM space_epochs WHERE space_id=? AND epoch=?",
                resultSet -> TypedKey.parse(resultSet.getString("access_key")), spaceId, epoch);
        if(access == null || proof == null || proof.admin() || proof.owner())
        {
            throw new SocialboxException(StandardError.ACCESS_INVALID, ERROR_ACCESS);
        }

        verify(new Keys(epoch, access, null, null, current.deleted(), false), space, session, "spacesGetKeys", SpaceCryptography.digestGetKeys(epoch, tags), proof, false);
        if(!tags.isEmpty())
        {
            List<SlotRow> rows = DatabaseConnection.query("""
                    SELECT s.epoch, s.base, s.tag, s.encapsulation, s.wrapped_key
                    FROM space_slots s
                    JOIN space_epochs e ON e.space_id=s.space_id AND e.epoch=s.epoch AND e.keys_uuid=s.keys_uuid
                    WHERE s.space_id=? AND s.epoch>? AND s.tag IN (?)
                    ORDER BY s.epoch
                    """, PrivateSpaceManager::mapSlot, spaceId, epoch, tags);
            if(!rows.isEmpty())
            {
                SlotRow first = rows.getFirst();
                return new SpaceKeys(first.epoch(), first.base(), current.epoch(), rows.stream().filter(row -> row.epoch() == first.epoch())
                        .map(SlotRow::slot).toList());
            }
        }

        return DatabaseConnection.queryOne("""
                SELECT epoch, base
                FROM space_epochs
                WHERE space_id=? AND epoch>=?
                ORDER BY epoch=? , epoch LIMIT 1
                """, resultSet -> new SpaceKeys(resultSet.getLong("epoch"), resultSet.getLong("base"), current.epoch(), List.of()), spaceId, epoch, epoch);
    }

    /**
     * A stored slot of an epoch.
     *
     * @param epoch The epoch.
     * @param base The epoch its tag derives from.
     * @param slot The slot.
     */
    private record SlotRow(long epoch, long base, SpaceKeySlot slot)
    {
    }

    /**
     * Removes the slots of epochs that started long ago, and those no rekey named within a day.
     *
     * @return The slots removed.
     */
    public static int cleanupKeys()
    {
        long now = System.currentTimeMillis();
        int removed = 0;
        for(String address : DatabaseConnection.query("""
                SELECT DISTINCT b.address
                FROM space_slots s
                JOIN spaces b ON b.id=s.space_id
                LEFT JOIN space_epochs e ON e.space_id=s.space_id AND e.epoch=s.epoch AND e.keys_uuid=s.keys_uuid
                WHERE s.created<? AND (s.created<? OR e.epoch IS NULL)
                LIMIT %s
                """.formatted(CLEANUP_BATCH), resultSet -> resultSet.getString("address"), now - DAY, now - ProtocolConstant.SPACE_KEYS_RETENTION.getValue()))
        {
            removed += DatabaseConnection.withRowLock(DatabaseTable.SPACES, "address", address, () ->
            {
                long spaceId = id(address);
                int count = DatabaseConnection.update("""
                        DELETE s
                        FROM space_slots s
                        LEFT JOIN space_epochs e ON e.space_id=s.space_id AND e.epoch=s.epoch AND e.keys_uuid=s.keys_uuid
                        WHERE s.space_id=? AND s.created<? AND (s.created<? OR e.epoch IS NULL)
                        """, spaceId, now - DAY, now - ProtocolConstant.SPACE_KEYS_RETENTION.getValue());
                releaseBytes(address, (long) count * SpaceKeySlot.size());
                return count;
            });
        }

        return removed;
    }

    /**
     * Refuses an epoch that is not the next one.
     *
     * @param epoch The epoch.
     * @param current The space's current epoch.
     * @throws SocialboxException With CONFLICT if it is not.
     */
    private static void requireNext(long epoch, long current)
    {
        if(epoch != current + 1)
        {
            throw new SocialboxException(StandardError.CONFLICT, "The next epoch is " + (current + 1));
        }
    }

    /**
     * Removes content records of a space (never governance) until enough bytes are free, the oldest of the writer
     * session that holds the most first, so a member filling the space with junk pushes out its own records before
     * anyone else's. Members keep what they already read, and the space keeps working instead of refusing every write.
     *
     * @param space The space.
     * @param needed The bytes to free.
     * @return The bytes freed.
     */
    private static long makeRoom(SpaceAddressInterface space, long needed)
    {
        long[] freed = {0};
        List<UUID> victims = new ArrayList<>();
        long spaceId = id(space);
        UUID busiest = DatabaseConnection.queryOne("""
                SELECT writer
                FROM space_records
                WHERE space_id=? AND class='content' AND writer IS NOT NULL
                GROUP BY writer
                ORDER BY SUM(LENGTH(sealed)) DESC LIMIT 1
                """, resultSet -> DatabaseConnection.uuid(resultSet, "writer"), spaceId);
        // Without a busiest writer no record names one, so all of them compare equal and only the age counts
        DatabaseConnection.query("""
                SELECT record_uuid, LENGTH(sealed) AS size
                FROM space_records
                WHERE space_id=? AND class='content'
                ORDER BY writer<=>? DESC, modseq LIMIT 5000
                """, resultSet ->
        {
            if(freed[0] < needed)
            {
                freed[0] += resultSet.getLong("size");
                victims.add(DatabaseConnection.uuid(resultSet, "record_uuid"));
            }

            return null;
        }, spaceId, busiest);
        if(victims.isEmpty())
        {
            return 0;
        }

        removeRecords(space.toString(), victims, freed[0]);
        return freed[0];
    }

    /**
     * Returns a private space's current position, which is its newest modseq.
     *
     * @param space The space.
     * @return The position.
     */
    public static long head(SpaceAddressInterface space)
    {
        Long modseq = DatabaseConnection.queryOne("SELECT modseq FROM spaces WHERE address=?", resultSet -> resultSet.getLong("modseq"), space);
        return modseq == null ? 0 : modseq;
    }

    /**
     * Returns records after a cursor, oldest first.
     *
     * @param space The space.
     * @param after The cursor.
     * @param limit The page size.
     * @return The page.
     */
    public static CursorPage<SealedRecord> get(SpaceAddressInterface space, long after, int limit)
    {
        keys(space);
        String topic = space.toString();
        Tail tail = SpaceReads.read(topic, "tail", () -> new Tail(DatabaseConnection.query("""
                SELECT record_uuid, epoch, class, created, sealed, modseq
                FROM space_records
                WHERE space_id=?
                ORDER BY modseq DESC LIMIT ?
                """, PrivateSpaceManager::mapRecord, id(topic), TAIL).reversed()));
        if(after >= tail.base())
        {
            int from = 0;
            while(from < tail.records().size() && tail.records().get(from).modseq() <= after)
            {
                from++;
            }

            return CursorPage.of(tail.records().subList(from, Math.min(tail.records().size(), from + limit + 1)), after, limit, SealedRecord::modseq, RECORD_BYTES, Configuration.getLimitsConfiguration().getPageBytes());
        }

        List<SealedRecord> rows = DatabaseConnection.query("""
                SELECT record_uuid, epoch, class, created, sealed, modseq
                FROM space_records
                WHERE space_id=? AND modseq>?
                ORDER BY modseq LIMIT ?
                """, PrivateSpaceManager::mapRecord, id(topic), after, limit + 1);
        return CursorPage.of(rows, after, limit, SealedRecord::modseq, RECORD_BYTES, Configuration.getLimitsConfiguration().getPageBytes());
    }

    /**
     * A space's newest records, oldest first.
     *
     * @param records The records.
     */
    private record Tail(List<SealedRecord> records)
    {
        /**
         * Returns the position from which the tail holds every record. A reader at or past it is served from the tail.
         * A full tail may have older records before it, so only readers at or past its first record qualify.
         *
         * @return The position, 0 if the tail holds every record there is.
         */
        long base()
        {
            return this.records.size() < TAIL ? 0 : this.records.getFirst().modseq();
        }
    }

    /**
     * Maps a row of a space's sealed records.
     *
     * @param resultSet The row.
     * @return The record.
     * @throws SQLException If reading fails.
     */
    private static SealedRecord mapRecord(ResultSet resultSet) throws SQLException
    {
        return new SealedRecord(DatabaseConnection.uuid(resultSet, "record_uuid"), resultSet.getLong("epoch"),
                NamedEnumInterface.fromName(RecordClass.class, resultSet.getString("class")), resultSet.getBytes("sealed"),
                resultSet.getLong("modseq"), resultSet.getLong("created"));
    }

    /**
     * Moves the space to its next epoch's keys and stores the log entry that names them, all or nothing. Proofs of the old
     * keys stop working. An entry written meanwhile could take the place of the rekey's in the log, and nobody could
     * check the new keys then, so the rekey is refused when the caller has not read the newest entry.
     *
     * @param space The space.
     * @param rekey What the caller asks for.
     * @param writer The session storing the entry.
     * @throws SocialboxException With CONFLICT if the epoch is not the next one or the log went on, NOT_FOUND if no slot was
     *                            stored for the set.
     */
    public static void rekey(SpaceAddressInterface space, CoreMethods.SpacesRekey rekey, UUID writer)
    {
        if(!rekey.accessKey().isAlgorithm(Algorithm.ML_DSA_65) || !rekey.adminKey().isAlgorithm(Algorithm.ML_DSA_65))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Space keys are ml-dsa-65 keys");
        }

        if(rekey.records().isEmpty() || !rekey.records().stream().allMatch(record -> record.recordClass() == RecordClass.LOG))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A rekey stores the log entry that names its keys");
        }

        long total = requireRecords(rekey.records(), rekey.epoch());
        requireLive(space);
        DatabaseConnection.withRowLock(DatabaseTable.SPACES, "address", space.toString(), () ->
        {
            long spaceId = id(space);
            Long[] state = DatabaseConnection.queryOne("SELECT epoch, modseq, bytes, deleted FROM spaces WHERE address=?", resultSet ->
                    new Long[]{resultSet.getLong("epoch"), resultSet.getLong("modseq"), resultSet.getLong("bytes"), resultSet.getLong("deleted")}, space);
            if(state[3] > 0)
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "The space was deleted");
            }

            requireNext(rekey.epoch(), state[0]);
            if(DatabaseConnection.count("SELECT COUNT(*) FROM space_records WHERE space_id=? AND class='log' AND modseq>?", spaceId, rekey.seen()) > 0)
            {
                throw new SocialboxException(StandardError.CONFLICT, "The space's log went on meanwhile");
            }

            Long base = DatabaseConnection.queryOne("SELECT base FROM space_slots WHERE space_id=? AND epoch=? AND keys_uuid=? LIMIT 1",
                    resultSet -> resultSet.getLong("base"), spaceId, rekey.epoch(), rekey.keysUuid());
            if(base == null)
            {
                throw new SocialboxException(StandardError.NOT_FOUND, "No key slots were stored for this rekey");
            }

            long limit = Configuration.getLimitsConfiguration().get(privateBytesLimit(space));
            if(state[2] + total > limit && state[2] - makeRoom(space, state[2] + total - limit * 9 / 10) + total > limit)
            {
                throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The space is full of records that are kept");
            }

            DatabaseConnection.update("""
                    INSERT INTO space_epochs (space_id, epoch, access_key, admin_key, keys_uuid, base, created)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, spaceId, rekey.epoch(), rekey.accessKey(), rekey.adminKey(), rekey.keysUuid(), base, System.currentTimeMillis());
            DatabaseConnection.update("UPDATE spaces SET epoch=? WHERE address=?", rekey.epoch(), space);
            store(space, rekey.records(), state[1], writer);
            return null;
        });

        KEYS.invalidate(space.toString());
        UpdateHub.end(space.toString());
    }

    /**
     * Deletes records.
     *
     * @param space The space.
     * @param recordUuids The records.
     * @return The number deleted.
     */
    public static int purge(SpaceAddressInterface space, List<UUID> recordUuids)
    {
        // A deleted space keeps its governance, the owner's sealed delete entry included
        requireLive(space);
        if(recordUuids.isEmpty())
        {
            return 0;
        }

        return DatabaseConnection.withRowLock(DatabaseTable.SPACES, "address", space.toString(), () ->
        {
            if(DatabaseConnection.count("SELECT COUNT(*) FROM space_records WHERE space_id=? AND record_uuid IN (?) AND class='log'", id(space),
                    recordUuids) > 0)
            {
                // Members chain what they read of the log, so none of it may go
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Records of the log are kept for good");
            }

            long freed = DatabaseConnection.count("SELECT IFNULL(SUM(LENGTH(sealed)), 0) FROM space_records WHERE space_id=? AND record_uuid IN (?)", id(space),
                    recordUuids);
            return removeRecords(space.toString(), recordUuids, freed);
        });
    }

    /**
     * Deletes a private space for its owner. From now on it takes no records, keys, files or policies, and its content
     * records and files are removed at once. Its governance records stay, so members still read the owner's sealed
     * {@code delete} entry, and its name stays taken.
     *
     * @param space The space.
     * @return True if it was deleted now, false if it was deleted before.
     */
    public static boolean delete(SpaceAddressInterface space)
    {
        boolean deleted = DatabaseConnection.withRowLock(DatabaseTable.SPACES, "address", space.toString(), () ->
        {
            if(DatabaseConnection.update("UPDATE spaces SET deleted=? WHERE address=? AND deleted=0", System.currentTimeMillis(), space) == 0)
            {
                return false;
            }

            removeContent(space.toString());
            PictureManager.clear(space.toString());
            UpdateHub.changedAfterCommit(space.toString());
            return true;
        });
        KEYS.invalidate(space.toString());
        removeFiles(space.toString());
        return deleted;
    }

    /**
     * Withholds a private space (management function set). The server cannot read it, so it deletes it as its owner
     * would, without the owner's proof, and marks it withheld, so members writing to it learn why from SPACE_WITHHELD.
     * Every call that names it answers so from then on.
     *
     * @param space The space.
     * @throws SocialboxException With NOT_FOUND if there is no such space, SPACE_WITHHELD if it was withheld before.
     */
    public static void withhold(SpaceAddressInterface space)
    {
        keys(space);
        DatabaseConnection.withRowLock(DatabaseTable.SPACES, "address", space.toString(), () ->
        {
            DatabaseConnection.update("UPDATE spaces SET withheld=1, deleted=IF(deleted=0, ?, deleted) WHERE address=?", System.currentTimeMillis(), space);
            removeContent(space.toString());
            PictureManager.clear(space.toString());
            UpdateHub.changedAfterCommit(space.toString());
            return null;
        });
        DatabaseConnection.afterCommit(() ->
        {
            KEYS.invalidate(space.toString());
            UpdateHub.end(space.toString());
            removeFiles(space.toString());
        });
    }

    /**
     * Lists the private spaces of one type this server hosts, newest first, with only what the server holds of them.
     *
     * @param type The space type, {@code board} or {@code chat}.
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<ManagementSpaceInfo> hosted(String type, int page, int size)
    {
        return DatabaseConnection.queryPage("""
                SELECT address, bytes, withheld, created
                FROM spaces
                WHERE type=?
                ORDER BY created DESC, address
                """, resultSet ->
                new ManagementSpaceInfo(resultSet.getString("address"), true, null, false, 0, resultSet.getLong("bytes"), resultSet.getBoolean("withheld"),
                        resultSet.getLong("created")), page, size, type);
    }

    /**
     * Returns the id that a space's child rows key on.
     *
     * @param space The space or its address.
     * @return The id, {@link SpaceIds#NONE} if there is no such space.
     */
    private static long id(Object space)
    {
        return SpaceIds.of(DatabaseTable.SPACES, space);
    }

    /**
     * Maps a row of {@code space_slots}.
     *
     * @param resultSet The row.
     * @return The slot.
     * @throws SQLException If reading fails.
     */
    private static SlotRow mapSlot(ResultSet resultSet) throws SQLException
    {
        return new SlotRow(resultSet.getLong("epoch"), resultSet.getLong("base"), new SpaceKeySlot(resultSet.getBytes("tag"), resultSet.getBytes("encapsulation"),
                resultSet.getBytes("wrapped_key")));
    }

    /**
     * Refuses changes to a space its owner deleted, and calls in it.
     *
     * @param space The space.
     * @return The space's keys.
     * @throws SocialboxException With NOT_FOUND if there is no such space, SPACE_WITHHELD if this server withheld it, FORBIDDEN if it was deleted.
     */
    public static Keys requireLive(SpaceAddressInterface space)
    {
        Keys keys = keys(space);
        if(keys.deleted() > 0)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The space was deleted");
        }

        return keys;
    }

    /**
     * Removes every content record of a space. Runs inside the space's lock.
     *
     * @param address The space's address.
     * @return The records removed.
     */
    private static int removeContent(String address)
    {
        long size = DatabaseConnection.count("SELECT IFNULL(SUM(LENGTH(sealed)), 0) FROM space_records WHERE space_id=? AND class='content'", id(address));
        int count = DatabaseConnection.update("DELETE FROM space_records WHERE space_id=? AND class='content'", id(address));
        size += (long) SpaceKeySlot.size() * DatabaseConnection.update("DELETE FROM space_slots WHERE space_id=?", id(address));
        DatabaseConnection.update("DELETE FROM container_refs WHERE container=?", address);
        forgetReads(address);
        releaseBytes(address, size);
        return count;
    }

    /**
     * Removes records of a space, frees what they took and lets go of the files they declared. Runs inside the space's
     * lock.
     *
     * @param address The space.
     * @param records The records.
     * @param size Their sealed bytes.
     * @return The number removed.
     */
    private static int removeRecords(String address, List<UUID> records, long size)
    {
        int count = DatabaseConnection.update("DELETE FROM space_records WHERE space_id=? AND record_uuid IN (?)", id(address), records);
        ContainerRefs.release(address, records);
        // The cached newest records would otherwise serve the removed ones until the next write
        forgetReads(address);
        releaseBytes(address, size);
        return count;
    }

    /**
     * Stops shared reads of a space made before its records were removed from being served once the removal commits.
     *
     * @param address The space's address.
     */
    private static void forgetReads(String address)
    {
        DatabaseConnection.afterCommit(() -> SpaceReads.changed(address));
    }

    /**
     * Removes the complete files of a deleted space's container, in a batch.
     *
     * @param container The container.
     */
    private static void removeFiles(String container)
    {
        for(UUID file : DatabaseConnection.query("SELECT file_uuid FROM files WHERE container=? AND status=? AND completed>0 LIMIT 500",
                resultSet -> DatabaseConnection.uuid(resultSet, "file_uuid"), container, FileStatus.COMPLETE.getName()))
        {
            FileInfo information = FileManager.get(file);
            if(information != null)
            {
                FileManager.delete(information);
            }
        }
    }

    /**
     * Reserves a private space's quota for a file uploaded into its container (anonymously, with a proof). Files share
     * the space's limit with its records, and take at most half of it, so a member uploading files never forces the
     * records out (only content records make room for records).
     *
     * @param space The space.
     * @param sealedSize The sealed size of the file.
     * @return True if reserved, false if the space is full or unknown.
     */
    public static boolean reserve(SpaceAddressInterface space, long sealedSize)
    {
        if(keys(space).deleted() > 0)
        {
            return false;
        }

        long limit = Configuration.getLimitsConfiguration().get(privateBytesLimit(space));
        return DatabaseConnection.update("""
                UPDATE spaces
                SET bytes=bytes+?, file_bytes=file_bytes+?
                WHERE address=? AND bytes+?<=? AND file_bytes+?<=?
                """, sealedSize, sealedSize, space, sealedSize, limit, sealedSize, limit / 2) > 0;
    }

    /**
     * Releases what {@link #reserve} reserved.
     *
     * @param space The space.
     * @param sealedSize The sealed size of the file.
     */
    public static void release(SpaceAddressInterface space, long sealedSize)
    {
        DatabaseConnection.update("UPDATE spaces SET bytes=GREATEST(0, bytes-?), file_bytes=GREATEST(0, file_bytes-?) WHERE address=?", sealedSize, sealedSize,
                space);
    }

    /**
     * Returns the limit of a private space's bytes, by its type.
     *
     * @param space The space.
     * @return The limit.
     */
    private static ServerLimit privateBytesLimit(SpaceAddressInterface space)
    {
        return switch(space.spaceType())
        {
            case BOARD -> ServerLimit.BOARDS_MAX_PRIVATE_BYTES;
            case CHAT -> ServerLimit.CHATS_MAX_HISTORY_BYTES;
        };
    }

    /**
     * Returns a space's current keys.
     *
     * @param space The space.
     * @return The keys.
     * @throws SocialboxException With NOT_FOUND if there is no such private space, SPACE_WITHHELD if this server
     * withheld it.
     */
    private static Keys keys(SpaceAddressInterface space)
    {
        Keys keys = KEYS.get(space.toString(), key -> loadKeys(space));
        if(keys == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
        }

        if(keys.withheld())
        {
            throw new SocialboxException(StandardError.SPACE_WITHHELD, "This server withheld the space");
        }

        return keys;
    }

    /**
     * Loads a space's current keys.
     *
     * @param space The space.
     * @return The keys.
     */
    private static Keys loadKeys(SpaceAddressInterface space)
    {
        if(!space.isPrivate())
        {
            return null;
        }

        return DatabaseConnection.queryOne("""
                SELECT e.epoch, e.access_key, e.admin_key, b.owner_key, b.deleted, b.withheld
                FROM spaces b
                JOIN space_epochs e ON e.space_id=b.id AND e.epoch=b.epoch
                WHERE b.address=?
                """, resultSet ->
        {
            String ownerKey = resultSet.getString("owner_key");
            return new Keys(resultSet.getLong("epoch"), TypedKey.parse(resultSet.getString("access_key")), TypedKey.parse(resultSet.getString(
                    "admin_key")), ownerKey == null ? null : TypedKey.parse(ownerKey), resultSet.getLong("deleted"),
                    resultSet.getBoolean("withheld"));
        }, space);
    }

    /**
     * Verifies a proof against keys.
     *
     * @param keys The space's keys.
     * @param space The space.
     * @param session The session that gave the proof.
     * @param method The method it is for.
     * @param digest The digest of what the call names.
     * @param proof The proof, may be null.
     * @param admin Whether it must prove the administrator key.
     * @throws SocialboxException With ACCESS_INVALID if the proof does not hold.
     */
    private static void verify(Keys keys, SpaceAddressInterface space, SessionRow session, String method, byte[] digest, SpaceProof proof, boolean admin)
    {
        long skew = Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_CLOCK_SKEW);
        if(proof == null || proof.signature() == null || (!proof.owner() && proof.epoch() != keys.epoch()) ||
                (admin && !proof.admin() && !proof.owner()) ||
                (proof.admin() && proof.owner()) || (proof.owner() && keys.ownerKey() == null) ||
                Math.abs(System.currentTimeMillis() - proof.time()) > skew)
        {
            throw new SocialboxException(StandardError.ACCESS_INVALID, ERROR_ACCESS);
        }

        TypedKey key = proof.owner() ? keys.ownerKey() : proof.admin() ? keys.adminKey() : keys.accessKey();
        if(!Cryptography.verify(key, SpaceCryptography.proofInput(space, proof.epoch(), session.getUuid(), method, digest, proof.time()), proof.signature()))
        {
            throw new SocialboxException(StandardError.ACCESS_INVALID, ERROR_ACCESS);
        }
    }

    /**
     * A space's current keys.
     *
     * @param epoch The epoch.
     * @param accessKey The member access key.
     * @param adminKey The administrator key.
     * @param ownerKey The owner key, null for a space created without one.
     * @param deleted When the owner deleted the space (ms), 0 while it lives.
     * @param withheld Whether this server withheld it (management function set), which also deleted it.
     */
    private record Keys(long epoch, TypedKey accessKey, TypedKey adminKey, TypedKey ownerKey, long deleted, boolean withheld)
    {
    }

    /**
     * Lowers a space's stored bytes by what it no longer holds, never below zero.
     *
     * @param address The space's address.
     * @param bytes The bytes freed.
     */
    private static void releaseBytes(String address, long bytes)
    {
        DatabaseConnection.update("UPDATE spaces SET bytes=GREATEST(0, bytes-?) WHERE address=?", bytes, address);
    }
}
