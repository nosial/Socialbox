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

import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.WriteBehind;

import java.time.Duration;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class SessionKeyManager
{
    private static final long PERSIST_INTERVAL = 60_000;
    private static final Cache<String, Activity> ACTIVITY = Caffeine.newBuilder().maximumSize(1_000_000).expireAfterAccess(Duration.ofMinutes(10)).build();

    /**
     * Records the keys an account log append added, rotated or revoked. Runs inside the append's transaction.
     *
     * @param accountUuid The account.
     * @param added Session signing keys added, and a new account kex key.
     * @param removed Session signing keys revoked, and a replaced account kex key.
     */
    public static void recordKeys(UUID accountUuid, Collection<TypedKey> added, Collection<TypedKey> removed)
    {
        long now = System.currentTimeMillis();
        DatabaseConnection.batch("""
                INSERT IGNORE INTO session_keys (account_uuid, recipient_hash, recipient, last_active)
                VALUES (?, ?, ?, ?)
                """, added.stream().map(key -> new Object[]{accountUuid.toString(), key.fingerprint(), key.toString(), now}).toList());

        for(TypedKey key : removed)
        {
            DatabaseConnection.update("DELETE FROM session_keys WHERE account_uuid=? AND recipient_hash=?", accountUuid, key.fingerprint());
            ACTIVITY.invalidate(cacheKey(accountUuid, key));
        }
    }

    /**
     * Stores the key boxes of a new generation, replacing older ones, and drops the boxes of every recipient the
     * generation left out. Runs inside the append's transaction.
     *
     * @param accountUuid The account.
     * @param boxes The boxes, one per included session plus one for the account kex key.
     */
    public static void storeBoxes(UUID accountUuid, List<KeyBox> boxes)
    {
        DatabaseConnection.update("UPDATE session_keys SET key_box=NULL, generation=NULL WHERE account_uuid=?", accountUuid);
        long now = System.currentTimeMillis();
        DatabaseConnection.batch("""
                INSERT INTO session_keys (account_uuid, recipient_hash, recipient, generation, key_box, last_active)
                VALUES (?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE generation=VALUES(generation), key_box=VALUES(key_box)
                """,
                boxes.stream().map(box -> new Object[]{accountUuid.toString(), box.recipient().fingerprint(), box.recipient().toString(), box.generation(),
                        Codec.encode(Encoding.MSGPACK, box.box()), now}).toList());
    }

    /**
     * Returns the newest key box sealed to a recipient.
     *
     * @param accountUuid The account.
     * @param recipient A session signing key or the account kex key.
     * @return The box, null if there is none (the recipient was left out, or no generation was started).
     */
    public static KeyBox getBox(UUID accountUuid, TypedKey recipient)
    {
        return DatabaseConnection.queryOne("""
                SELECT generation, key_box
                FROM session_keys
                WHERE account_uuid=? AND recipient_hash=? AND key_box IS NOT NULL
                """, resultSet -> new KeyBox(recipient, resultSet.getLong("generation"),
                        Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("key_box"), SealedKey.class), AccountLogManager.getChain(accountUuid)),
                accountUuid, recipient.fingerprint());
    }

    /**
     * Records that a session key was used. This is cheap, because it is kept in memory and persisted at most once a
     * minute.
     *
     * @param accountUuid The account.
     * @param sessionKey The session signing key.
     */
    public static void touch(UUID accountUuid, TypedKey sessionKey)
    {
        long now = System.currentTimeMillis();
        Activity activity = ACTIVITY.get(cacheKey(accountUuid, sessionKey), key -> new Activity(loadLastActive(accountUuid, sessionKey)));
        activity.lastActive = Math.max(activity.lastActive, now);
        if(now - activity.persisted >= PERSIST_INTERVAL)
        {
            activity.persisted = now;
            WriteBehind.submit(accountUuid, () -> DatabaseConnection.update("UPDATE session_keys SET last_active=GREATEST(last_active, ?) WHERE account_uuid=? AND recipient_hash=?",
                    now, accountUuid, sessionKey.fingerprint()));
        }
    }

    /**
     * Returns whether this server no longer serves a session key because it was not used within the session lifetime.
     * A key without a row (stored before rows existed) counts as just used.
     *
     * @param accountUuid The account.
     * @param sessionKey The session signing key.
     * @return True if expired here.
     */
    public static boolean isExpired(UUID accountUuid, TypedKey sessionKey)
    {
        Activity activity = ACTIVITY.get(cacheKey(accountUuid, sessionKey), key -> new Activity(loadLastActive(accountUuid, sessionKey)));
        long lifetime = Configuration.getLimitsConfiguration().get(ServerProperty.SESSION_LIFETIME);
        return System.currentTimeMillis() - activity.lastActive > lifetime;
    }

    /**
     * Drops the key boxes of session keys that expired here, so a session that returns after its lifetime cannot pick
     * up later generations from this server.
     *
     * @return The number of dropped boxes.
     */
    public static int dropExpiredBoxes()
    {
        long cutoff = System.currentTimeMillis() - Configuration.getLimitsConfiguration().get(ServerProperty.SESSION_LIFETIME);
        // In bounded steps through the last_active index, because one statement over every row would hold a long
        // transaction
        int total = 0;
        int dropped;
        do
        {
            dropped = DatabaseConnection.update("""
                    UPDATE session_keys
                    SET key_box=NULL, generation=NULL
                    WHERE last_active<? AND key_box IS NOT NULL AND recipient LIKE ?
                    LIMIT 1000
                    """, cutoff, Algorithm.ML_DSA_65.getName() + ":%");
            total += dropped;
        }
        while(dropped == 1000);

        return total;
    }

    /**
     * Loads when a session key was last used. A key seen for the first time counts as used now.
     *
     * @param accountUuid The account.
     * @param sessionKey The session key.
     * @return The time (ms).
     */
    private static long loadLastActive(UUID accountUuid, TypedKey sessionKey)
    {
        Long stored = DatabaseConnection.queryOne("SELECT last_active FROM session_keys WHERE account_uuid=? AND recipient_hash=?",
                resultSet -> resultSet.getLong("last_active"), accountUuid, sessionKey.fingerprint());
        if(stored != null)
        {
            return stored;
        }

        long now = System.currentTimeMillis();
        DatabaseConnection.update("""
                INSERT IGNORE INTO session_keys (account_uuid, recipient_hash, recipient, last_active)
                VALUES (?, ?, ?, ?)
                """, accountUuid, sessionKey.fingerprint(), sessionKey, now);
        return now;
    }

    /**
     * Returns the key a session key's activity is cached under.
     *
     * @param accountUuid The account.
     * @param key The session key.
     * @return The cache key.
     */
    private static String cacheKey(UUID accountUuid, TypedKey key)
    {
        return accountUuid + "/" + HexFormat.of().formatHex(Objects.requireNonNull(key).fingerprint());
    }

    private static final class Activity
    {
        private volatile long lastActive;
        private volatile long persisted;

        /**
         * Creates the activity of a key as it is stored.
         *
         * @param lastActive When it was last used (ms).
         */
        private Activity(long lastActive)
        {
            this.lastActive = lastActive;
            this.persisted = lastActive;
        }
    }
}
