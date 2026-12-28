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

import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.sync.SyncChange;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.sync.SyncWrite;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.DeviceAcks;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class SyncManager
{
    private static final String ERROR_MALFORMED_ID = "Record identifiers are 32 bytes";
    private static final String ERROR_DUPLICATE = "A record may only be written once per call";
    private static final String ERROR_MALFORMED_VALUE = "Values must be padded sealed values within the size limit";
    private static final String ERROR_GENERATION = "Values must be sealed under an existing generation";
    private static final String ERROR_DELETE_MISSING = "Only existing records can be deleted";
    private static final String ERROR_QUOTA = "The sync store is full";

    /**
     * Applies writes atomically, so all of them apply or none do. Each write must expect the stored revision (0 for a
     * new record).
     *
     * @param accountUuid The account.
     * @param writes The writes.
     * @param currentGeneration The account's newest root secret generation; values must be sealed under one up to it.
     * @return The changes, with their revisions and positions.
     * @throws SocialboxException With SYNC_CONFLICT (and the current revisions as data), QUOTA_EXCEEDED or RPC_INVALID_ARGUMENTS.
     */
    public static List<SyncChange> put(UUID accountUuid, List<SyncWrite> writes, int currentGeneration)
    {
        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        Set<String> seen = new HashSet<>();
        for(SyncWrite write : writes)
        {
            if(write.recordId() == null || write.recordId().length != SyncCryptography.RECORD_ID_LENGTH || write.expectedRevision() < 0)
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, ERROR_MALFORMED_ID);
            }

            if(!seen.add(hex(write.recordId())))
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, ERROR_DUPLICATE);
            }

            if(write.value() != null && !SyncCryptography.isWellFormedSealedValue(write.value().length, ProtocolConstant.MAX_CONTENT_SIZE.getInt()))
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, ERROR_MALFORMED_VALUE);
            }

            if(write.value() != null && (write.generation() < 1 || write.generation() > currentGeneration))
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, ERROR_GENERATION);
            }
        }

        return DatabaseConnection.withPeerLock(accountUuid, () ->
        {
            Map<String, SyncRecord> stored = getStored(accountUuid, writes);
            Map<String, Long> conflicts = new HashMap<>();
            long recordDelta = 0;
            long byteDelta = 0;
            long tombstoneDelta = 0;
            for(SyncWrite write : writes)
            {
                SyncRecord current = stored.get(hex(write.recordId()));
                long revision = current == null ? 0 : current.revision();
                if(revision != write.expectedRevision())
                {
                    conflicts.put(hex(write.recordId()), revision);
                    continue;
                }

                if(write.value() == null && (current == null || current.isDeleted()))
                {
                    throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, ERROR_DELETE_MISSING);
                }

                boolean wasLive = current != null && !current.isDeleted();
                recordDelta += (write.value() != null ? 1 : 0) - (wasLive ? 1 : 0);
                tombstoneDelta += (write.value() == null ? 1 : 0) - (current != null && current.isDeleted() ? 1 : 0);
                byteDelta += (write.value() != null ? write.value().length : 0) - (wasLive ? current.value().length : 0);
            }

            if(!conflicts.isEmpty())
            {
                throw new SocialboxException(StandardError.SYNC_CONFLICT, "A record changed since it was read", Map.of("current", conflicts));
            }

            SyncState state = getState(accountUuid);
            long maxRecords = limits.get(ServerLimit.SYNC_MAX_RECORDS);
            long maxBytes = limits.get(ServerLimit.SYNC_MAX_BYTES);
            boolean records = recordDelta > 0 && state.records() + recordDelta > maxRecords;
            if(records || (byteDelta > 0 && state.bytes() + byteDelta > maxBytes))
            {
                throw new SocialboxException(StandardError.QUOTA_EXCEEDED, ERROR_QUOTA, Map.of("limit", records ? maxRecords : maxBytes,
                        "records", state.records(), "records_limit", maxRecords, "bytes", state.bytes(), "bytes_limit", maxBytes, "scopes", List.of()));
            }

            long now = System.currentTimeMillis();
            long modseq = state.modseq();
            List<SyncChange> changes = new ArrayList<>(writes.size());
            List<Object> values = new ArrayList<>(writes.size() * 8);
            for(SyncWrite write : writes)
            {
                modseq++;
                long revision = write.expectedRevision() + 1;
                values.addAll(Arrays.asList(accountUuid.toString(), write.recordId(), revision, write.value() == null ? 0 : write.generation(), write.value(),
                        write.value() == null, modseq, now));
                changes.add(new SyncChange(write.recordId(), revision, modseq));
            }

            if(!writes.isEmpty())
            {
                DatabaseConnection.update("INSERT INTO sync_records (account_uuid, record_id, revision, generation, value, deleted, modseq, updated) VALUES " +
                        String.join(", ", Collections.nCopies(writes.size(), "(?, ?, ?, ?, ?, ?, ?, ?)")) + " ON DUPLICATE KEY UPDATE " +
                        "revision=VALUES(revision), generation=VALUES(generation), value=VALUES(value), deleted=VALUES(deleted), modseq=VALUES(modseq), " +
                        "updated=VALUES(updated)", values.toArray());
            }

            long tombstones = Math.max(0, state.tombstones() + tombstoneDelta);
            DatabaseConnection.update("INSERT INTO account_state (account_uuid, sync_modseq, sync_records, sync_bytes, sync_tombstones) VALUES (?, ?, ?, ?, ?) " +
                    "ON DUPLICATE KEY UPDATE sync_modseq=VALUES(sync_modseq), sync_records=VALUES(sync_records), sync_bytes=VALUES(sync_bytes), " +
                    "sync_tombstones=VALUES(sync_tombstones)", accountUuid.toString(), modseq, state.records() + recordDelta, state.bytes() + byteDelta,
                    tombstones);
            if(tombstoneDelta > 0 && tombstones > maxRecords)
            {
                compactLocked(accountUuid, true);
            }

            return changes;
        });
    }

    /**
     * Returns records by identifier. Unknown identifiers are left out.
     *
     * @param accountUuid The account.
     * @param recordIds The identifiers.
     * @return The records.
     */
    public static List<SyncRecord> get(UUID accountUuid, List<byte[]> recordIds)
    {
        if(recordIds.isEmpty())
        {
            return List.of();
        }

        List<Object> parameters = new ArrayList<>(recordIds.size() + 1);
        parameters.add(accountUuid.toString());
        parameters.addAll(recordIds);
        return DatabaseConnection.query("SELECT * FROM sync_records WHERE account_uuid=? AND record_id IN (" +
                DatabaseConnection.placeholders(recordIds.size()) + ")", SyncManager::mapRecord, parameters.toArray());
    }

    /**
     * Returns the store's current position, which is its newest modseq.
     *
     * @param accountUuid The account.
     * @return The position.
     */
    public static long head(UUID accountUuid)
    {
        return getState(accountUuid).modseq();
    }

    /**
     * Returns how much of the store an account uses.
     *
     * @param accountUuid The account.
     * @return The live records and their sealed bytes.
     */
    public static long[] usage(UUID accountUuid)
    {
        SyncState state = getState(accountUuid);
        return new long[]{state.records(), state.bytes()};
    }

    /**
     * Lists records changed after a cursor, oldest change first, tombstones included. A cursor older than the newest
     * purged tombstone is answered with {@code reset}. The client lists again from 0 and drops what it no longer sees.
     *
     * @param accountUuid The account.
     * @param after The cursor (a modseq), 0 for everything.
     * @param limit The page size.
     * @return The page.
     */
    public static CursorPage<SyncRecord> list(UUID accountUuid, long after, int limit)
    {
        if(after > 0 && after < getState(accountUuid).purgedModseq())
        {
            return new CursorPage<>(List.of(), 0, false, true);
        }

        List<SyncRecord> rows = DatabaseConnection.query("SELECT * FROM sync_records WHERE account_uuid=? AND modseq>? ORDER BY modseq LIMIT ?",
                SyncManager::mapRecord, accountUuid.toString(), after, limit + 1);
        return CursorPage.of(rows, after, limit, SyncRecord::modseq, record -> 256L + (record.value() == null ? 0 : record.value().length), Configuration.getLimitsConfiguration().getPageBytes());
    }

    /**
     * Records how far a device listed the store. It applied every change up to this position, so tombstones up to it
     * need not be kept for it. A position beyond the head is held to the head.
     *
     * @param deviceUuid The device.
     * @param accountUuid The account.
     * @param position The modseq it listed through.
     */
    public static void ack(UUID deviceUuid, UUID accountUuid, long position)
    {
        if(position > 0)
        {
            if(DeviceAcks.moves(deviceUuid, accountUuid, DeviceAcks.SYNC, position))
            {
                DeviceAcks.ack(deviceUuid, accountUuid, DeviceAcks.SYNC, Math.min(position, head(accountUuid)));
            }
        }
    }

    /**
     * Deletes tombstones older than the session lifetime, because any session still served was here within it and has
     * seen them. Cursors older than a purged tombstone get {@code reset}.
     *
     * @return The number of purged tombstones.
     */
    public static int purgeTombstones()
    {
        long cutoff = System.currentTimeMillis() - Configuration.getLimitsConfiguration().get(ServerProperty.SESSION_LIFETIME);
        List<Object[]> due = DatabaseConnection.query("SELECT account_uuid, MAX(modseq) AS through FROM sync_records WHERE deleted=1 AND updated<? " +
                "GROUP BY account_uuid LIMIT 500", resultSet -> new Object[]{DatabaseConnection.uuid(resultSet, "account_uuid"), resultSet.getLong("through")}, cutoff);
        int removed = 0;
        for(Object[] account : due)
        {
            UUID accountUuid = (UUID) account[0];
            long through = (long) account[1];
            removed += DatabaseConnection.withPeerLock(accountUuid, () -> purgeThrough(accountUuid, through));
        }

        return removed;
    }

    /**
     * Compacts an account's tombstones. Those every active device listed past go, so no active device has to
     * reset. Forced (the account's tombstones passed {@code sync_max_records}), the oldest go until a tenth of room is
     * left, and only a device behind them resets.
     *
     * @param accountUuid The account.
     * @param force Whether to go past what every active device listed.
     * @return The number of tombstones removed.
     */
    public static int compact(UUID accountUuid, boolean force)
    {
        return DatabaseConnection.withPeerLock(accountUuid, () -> compactLocked(accountUuid, force));
    }

    /**
     * Deletes the tombstones every active device listed past. Runs inside the account's lock.
     *
     * @param accountUuid The account.
     * @param force Whether the oldest others go too while more are left than nine tenths of the records the account may
     * have.
     * @return The tombstones deleted.
     */
    private static int compactLocked(UUID accountUuid, boolean force)
    {
        SyncState state = getState(accountUuid);
        Long acked = DeviceAcks.stored(accountUuid.toString(), DeviceAcks.SYNC);
        int removed = purgeThrough(accountUuid, acked == null ? 0 : Math.min(acked, state.modseq()));
        long keep = Configuration.getLimitsConfiguration().get(ServerLimit.SYNC_MAX_RECORDS) * 9 / 10;
        long left = getState(accountUuid).tombstones();
        if(force && left > keep)
        {
            Long through = DatabaseConnection.queryOne("SELECT modseq FROM sync_records WHERE account_uuid=? AND deleted=1 ORDER BY modseq LIMIT 1 OFFSET ?",
                    resultSet -> resultSet.getLong("modseq"), accountUuid.toString(), left - keep - 1);
            if(through != null)
            {
                removed += purgeThrough(accountUuid, through);
            }
        }

        return removed;
    }

    /**
     * Deletes an account's tombstones up to a position and remembers the highest, so older cursors reset.
     *
     * @param accountUuid The account.
     * @param through The position.
     * @return The tombstones deleted.
     */
    private static int purgeThrough(UUID accountUuid, long through)
    {
        if(through <= 0)
        {
            return 0;
        }

        long[] purged = DatabaseConnection.queryOne("SELECT COUNT(*) AS purged_count, IFNULL(MAX(modseq), 0) AS purged FROM sync_records WHERE account_uuid=? AND " +
                "deleted=1 AND modseq<=?", resultSet -> new long[]{resultSet.getLong("purged_count"), resultSet.getLong("purged")}, accountUuid.toString(), through);
        if(purged == null || purged[0] == 0)
        {
            return 0;
        }

        int[] removed = {0};
        DatabaseConnection.transaction(() ->
        {
            DatabaseConnection.update("UPDATE account_state SET sync_purged_modseq=GREATEST(sync_purged_modseq, ?), sync_tombstones=GREATEST(0, " +
                    "CAST(sync_tombstones AS SIGNED) - ?) WHERE account_uuid=?", purged[1], purged[0], accountUuid.toString());
            removed[0] = DatabaseConnection.update("DELETE FROM sync_records WHERE account_uuid=? AND deleted=1 AND modseq<=?", accountUuid.toString(), purged[1]);
        });
        return removed[0];
    }

    /**
     * Returns the stored records that writes replace.
     *
     * @param accountUuid The account.
     * @param writes The writes.
     * @return The records by identifier in hexadecimal, without those that do not exist.
     */
    private static Map<String, SyncRecord> getStored(UUID accountUuid, List<SyncWrite> writes)
    {
        Map<String, SyncRecord> stored = new HashMap<>();
        for(SyncRecord record : get(accountUuid, writes.stream().map(SyncWrite::recordId).toList()))
        {
            stored.put(hex(record.recordId()), record);
        }

        return stored;
    }

    /**
     * Returns the counters of an account's sync store.
     *
     * @param accountUuid The account.
     * @return The counters, all 0 if it has none.
     */
    private static SyncState getState(UUID accountUuid)
    {
        SyncState state = DatabaseConnection.queryOne("SELECT sync_modseq, sync_purged_modseq, sync_records, sync_bytes, sync_tombstones FROM account_state " +
                "WHERE account_uuid=?", resultSet -> new SyncState(resultSet.getLong("sync_modseq"), resultSet.getLong("sync_purged_modseq"),
                resultSet.getLong("sync_records"), resultSet.getLong("sync_bytes"), resultSet.getLong("sync_tombstones")), accountUuid.toString());
        return state == null ? new SyncState(0, 0, 0, 0, 0) : state;
    }

    /**
     * Maps a row of {@code sync_records}.
     *
     * @param resultSet The row.
     * @return The record.
     * @throws SQLException If reading fails.
     */
    private static SyncRecord mapRecord(ResultSet resultSet) throws SQLException
    {
        return new SyncRecord(resultSet.getBytes("record_id"), resultSet.getLong("revision"), resultSet.getLong("generation"),
                resultSet.getBytes("value"), resultSet.getLong("modseq"));
    }

    /**
     * Returns bytes in hexadecimal.
     *
     * @param value The bytes.
     * @return The text.
     */
    private static String hex(byte[] value)
    {
        return HexFormat.of().formatHex(value);
    }

    /**
     * The counters of an account's sync store.
     *
     * @param modseq The position of the last change.
     * @param purgedModseq The position up to which tombstones were deleted.
     * @param records How many records it holds.
     * @param bytes Their size in bytes.
     * @param tombstones How many tombstones it holds.
     */
    private record SyncState(long modseq, long purgedModseq, long records, long bytes, long tombstones)
    {
    }
}
