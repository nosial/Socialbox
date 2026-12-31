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

import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.objects.contacts.ReachPass;
import com.github.benmanes.caffeine.cache.Cache;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.enums.DatabaseTable;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.enums.PeerFlag;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.server.classes.Caches;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ProfileNotices;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.TransparencyLog;
import net.nosial.socialbox.server.objects.AccountRow;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.Set;
import java.util.stream.Collectors;

public final class AccountManager
{
    private static final Cache<UUID, Optional<AccountRow>> CACHE = Caches.create();
    private static final Cache<String, Optional<UUID>> USERNAME_CACHE = Caches.create();

    /**
     * Creates a pending account.
     *
     * @param username The username.
     * @param accountKey The account public key.
     * @param registrationKey The session key registering it, the only one that may continue the registration; null
     *                        for accounts made without a registration session.
     * @return The new account.
     */
    public static AccountRow createAccount(String username, TypedKey accountKey, TypedKey registrationKey)
    {
        username = username.toLowerCase(Locale.ROOT);
        UUID uuid = Uuids.generate();
        long now = System.currentTimeMillis();
        String flags = PeerAddress.isBotUsername(username) ? PeerFlag.BOT.name() : "";
        DatabaseConnection.update("""
                INSERT INTO accounts (uuid, username, account_key, registration_key, status, flags, created, updated, discoverable, reach_key,
                    block_salt)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, uuid, username, accountKey, registrationKey, AccountStatus.PENDING, flags, now, now, PeerAddress.isBotUsername(username),
                AccountRow.sealReachKey(uuid, Cryptography.randomBytes(ReachPass.LENGTH)),
                RelationshipManager.sealSalt(uuid, Cryptography.randomBytes(Cryptography.KEY_LENGTH)));
        return getAccount(uuid);
    }

    /**
     * Returns whether a session key may continue an account's pending registration, which only the key that started
     * it may.
     *
     * @param uuid The account.
     * @param sessionKey The session's identity key.
     * @return True if it is the registering key.
     */
    public static boolean isRegistrationKey(UUID uuid, TypedKey sessionKey)
    {
        String stored = DatabaseConnection.queryOne("SELECT registration_key FROM accounts WHERE uuid=?", resultSet -> resultSet.getString("registration_key"),
                uuid);
        return stored != null && sessionKey != null && TypedKey.parse(stored).equals(sessionKey);
    }

    /**
     * Returns an account.
     *
     * @param uuid The account identifier.
     * @return The account, or null if it does not exist.
     */
    public static AccountRow getAccount(UUID uuid)
    {
        return CACHE.get(uuid, key -> Optional.ofNullable(DatabaseConnection.queryOne("SELECT * FROM accounts WHERE uuid=?", AccountRow::fromResultSet,
                key))).orElse(null);
    }

    /**
     * Returns an account by username.
     *
     * @param username The username.
     * @return The account, or null if it does not exist.
     */
    public static AccountRow getAccountByUsername(String username)
    {
        // Usernames are stored folded to lower case
        username = username.toLowerCase(Locale.ROOT);
        // Only existing accounts are cached, because a missing name may be registered at any moment
        UUID uuid = USERNAME_CACHE.get(username, key -> Optional.ofNullable(DatabaseConnection.queryOne("SELECT uuid FROM accounts WHERE username=?",
                resultSet -> UUID.fromString(resultSet.getString("uuid")), key))).orElse(null);
        if(uuid == null)
        {
            USERNAME_CACHE.invalidate(username);
            return null;
        }

        AccountRow peer = getAccount(uuid);
        if(peer == null)
        {
            USERNAME_CACHE.invalidate(username);
        }

        return peer;
    }

    /**
     * Changes an account's status.
     *
     * @param uuid The account identifier.
     * @param status The new status.
     */
    public static void updateStatus(UUID uuid, AccountStatus status)
    {
        try
        {
            // Only a pending registration can be continued, so its key is dropped once the account leaves that state
            DatabaseConnection.update("UPDATE accounts SET status=?, registration_key=IF(?, registration_key, NULL), updated=? WHERE uuid=?", status,
                    status == AccountStatus.PENDING, System.currentTimeMillis(), uuid);
        }
        finally
        {
            invalidate(uuid);
        }

        ProfileNotices.changed(uuid, PrivacyState.PUBLIC);
        if(status != AccountStatus.ACTIVE)
        {
            endFollowers(uuid);
        }
    }

    /**
     * Changes whether an account can be found by anyone, or its reach key, which ends every pass made with the old one.
     *
     * @param uuid The account identifier.
     * @param reachKey The new reach key, null to keep it.
     * @param discoverable Whether it can be found by anyone, null to keep it.
     */
    public static void updateReach(UUID uuid, byte[] reachKey, Boolean discoverable)
    {
        try
        {
            DatabaseConnection.update("""
                    UPDATE accounts
                    SET reach_key=COALESCE(?, reach_key), discoverable=COALESCE(?, discoverable), updated=?
                    WHERE uuid=?
                    """, AccountRow.sealReachKey(uuid, reachKey), discoverable, System.currentTimeMillis(), uuid);
        }
        finally
        {
            invalidate(uuid);
        }

        endFollowers(uuid);
        ProfileNotices.settingsChanged(uuid);
    }

    private static void endFollowers(UUID uuid)
    {
        AccountRow account = getAccount(uuid);
        if(account != null)
        {
            ProfileNotices.end(account.getAddress());
        }
    }

    /**
     * Changes an account's key after its account log rotated it.
     *
     * @param uuid The account identifier.
     * @param accountKey The new account key.
     */
    public static void updateAccountKey(UUID uuid, TypedKey accountKey)
    {
        try
        {
            DatabaseConnection.update("UPDATE accounts SET account_key=?, updated=? WHERE uuid=?", accountKey, System.currentTimeMillis(), uuid);
        }
        finally
        {
            invalidate(uuid);
        }
    }

    /**
     * Sets or clears a stored peer flag of an account. The administrator flag is never stored here, because it
     * follows who administers the server.
     *
     * @param uuid The account identifier.
     * @param flag The flag.
     * @param set Whether to set it.
     * @return True if the flags changed.
     */
    public static boolean setFlag(UUID uuid, PeerFlag flag, boolean set)
    {
        AccountRow account = getAccount(uuid);
        if(account == null || flag == PeerFlag.ADMINISTRATOR || account.flags().contains(flag) == set)
        {
            return false;
        }

        Set<PeerFlag> flags = EnumSet.noneOf(PeerFlag.class);
        flags.addAll(account.flags());
        flags.remove(PeerFlag.ADMINISTRATOR);
        if(set)
        {
            flags.add(flag);
        }
        else
        {
            flags.remove(flag);
        }

        try
        {
            DatabaseConnection.update("UPDATE accounts SET flags=?, updated=? WHERE uuid=?", flags.stream().map(Enum::name).collect(Collectors.joining(",")),
                    System.currentTimeMillis(), uuid);
        }
        finally
        {
            CACHE.invalidate(uuid);
        }

        ProfileNotices.changed(uuid, PrivacyState.PUBLIC);
        return true;
    }

    /**
     * Lists the accounts that finished registering, newest first.
     *
     * @param query Text the username starts with, may be null.
     * @param status Only accounts of this status, null for active and disabled ones.
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<AccountRow> list(String query, AccountStatus status, int page, int size)
    {
        String prefix = query == null ? "" : Spaces.escapeLike(query.strip().toLowerCase(Locale.ROOT));
        return DatabaseConnection.queryPage("""
                SELECT *
                FROM accounts
                WHERE status<>? AND (? IS NULL OR status=?) AND username LIKE ?
                ORDER BY created DESC, uuid
                """, AccountRow::fromResultSet, page, size, AccountStatus.PENDING, status, status, prefix + "%");
    }

    /**
     * Counts the accounts of each status.
     *
     * @return The counts, 0 for a status without accounts.
     */
    public static Map<AccountStatus, Long> countByStatus()
    {
        Map<AccountStatus, Long> counts = new EnumMap<>(AccountStatus.class);
        for(AccountStatus status : AccountStatus.values())
        {
            counts.put(status, 0L);
        }

        DatabaseConnection.query("SELECT status, COUNT(*) AS accounts FROM accounts GROUP BY status",
                resultSet -> counts.put(AccountStatus.valueOf(resultSet.getString("status")), resultSet.getLong("accounts")));
        return counts;
    }

    /**
     * Deletes an account and everything that belongs to it.
     *
     * @param uuid The account identifier.
     */
    public static void deleteAccount(UUID uuid)
    {
        AccountRow account = getAccount(uuid);
        try
        {
            if(account != null)
            {
                PictureManager.clearAccount(account.getAddress());
            }

            DatabaseConnection.update("DELETE FROM accounts WHERE uuid=?", uuid);
            if(account != null)
            {
                // Out of the transparency map once gone, as a rebuild would leave it (core section 5.10)
                DatabaseConnection.afterCommit(() -> TransparencyLog.remove(account.getAddress()));
            }
        }
        finally
        {
            Administrators.forget(uuid);
            invalidate(uuid);
            DatabaseConnection.afterCommit(() -> USERNAME_CACHE.asMap().values().removeIf(cached -> cached.isPresent() && cached.get().equals(uuid)));
        }

        if(account != null)
        {
            ProfileNotices.end(account.getAddress());
        }
    }

    /**
     * Invalidates the cache for the given account and schedules an additional invalidation
     * after the current database transaction commits.
     *
     * @param uuid The unique identifier of the account to invalidate.
     */
    public static void invalidate(UUID uuid)
    {
        CACHE.invalidate(uuid);
        DatabaseConnection.afterCommit(() -> CACHE.invalidate(uuid));
    }

    /**
     * Drops every row that refers to a moved account but its log and its relationship lists. They pass to a fresh row of
     * the same name and the old one is deleted, so whatever else refers to an account goes with it.
     *
     * @param account The moved account.
     */
    public static void strip(AccountRow account)
    {
        String old = account.uuid().toString();
        UUID freshUuid = Uuids.generate();
        String fresh = freshUuid.toString();
        PictureManager.clearAccount(account.getAddress());
        try
        {
            DatabaseConnection.transaction(() ->
            {
                // Two accounts never share a name, so the old row gives it up first; no username holds a space
                DatabaseConnection.update("UPDATE accounts SET username=? WHERE uuid=?", " " + old.replace("-", "").substring(1), old);
                DatabaseConnection.update("""
                        INSERT INTO accounts (uuid, username, account_key, status, flags, discoverable, reach_key, block_salt, created, updated)
                        SELECT ?, ?, account_key, status, flags, discoverable, ?, ?, created, updated
                        FROM accounts
                        WHERE uuid=?
                        """, fresh, account.username(), AccountRow.sealReachKey(freshUuid, account.reachKey()),
                        RelationshipManager.sealSalt(freshUuid, RelationshipManager.salt(account.uuid())), old);
                for(DatabaseTable table : List.of(DatabaseTable.ACCOUNT_LOG, DatabaseTable.ACCOUNT_LOG_VOID, DatabaseTable.ACCOUNT_RECEIPTS, DatabaseTable.BLOCKS,
                        DatabaseTable.GRANT_REVOCATIONS))
                {
                    DatabaseConnection.update("UPDATE " + table.getTableName() + " SET account_uuid=? WHERE account_uuid=?", fresh, old);
                }

                DatabaseConnection.update("DELETE FROM accounts WHERE uuid=?", old);
            });
        }
        finally
        {
            CACHE.invalidate(account.uuid());
            USERNAME_CACHE.invalidate(account.username());
        }
    }
}
