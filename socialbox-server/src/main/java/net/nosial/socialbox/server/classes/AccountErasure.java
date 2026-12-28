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

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.NotificationDetails;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.BotManager;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.AccountRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class AccountErasure
{
    private static final Logger log = LoggerFactory.getLogger(AccountErasure.class);
    private static final String TOPIC = "account.erase";

    /**
     * Deletes a local account and everything this server holds of it: its sessions, the bots it owns, its personal
     * board with its log, its mailbox, what it still had to send, and every row that refers to it.
     *
     * @param account The account.
     */
    public static void erase(AccountRow account)
    {
        erase(account, () -> {});
    }

    /**
     * Erases an account and records it in the transaction that deletes it.
     *
     * @param account The account.
     * @param record Records the erasure.
     */
    public static void erase(AccountRow account, Runnable record)
    {
        eraseContent(account);
        DatabaseConnection.transaction(() ->
        {
            AccountManager.deleteAccount(account.uuid());
            record.run();
        });
        AccountLogManager.invalidate(account.uuid());
    }

    /**
     * Erases what a moved account left here. Its name, its log, which says where it went, and the lists that decide
     * who may read that log stay.
     *
     * @param account The account.
     */
    private static void eraseMoved(AccountRow account)
    {
        eraseContent(account);
        AccountManager.strip(account);
        AccountLogManager.invalidate(account.uuid());
    }

    /**
     * Erases everything an account holds here but its own row, its log and its lists.
     *
     * @param account The account.
     */
    private static void eraseContent(AccountRow account)
    {
        SessionManager.closeSessionsOfAccount(account.uuid());
        BotManager.deleteOwnedBy(account.uuid());
        if(Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.BOARDS) && !account.getAddress().isBot())
        {
            BoardManager.removePersonal(account.getAddress());
        }

        if(Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.INBOX))
        {
            InboxManager.erase(account.uuid());
            Alerts.erase(account.uuid());
        }

        DirectChatManager.erase(account.uuid());
        DeviceAcks.erase(account.uuid());
        EventJournal.erase(account.uuid());
        Federation.forgetAddress(account.getAddress());
        DatabaseConnection.update("UPDATE files SET status=?, owner_account_uuid=NULL WHERE owner_account_uuid=?", FileStatus.DELETED.getName(), account.uuid().toString());
    }

    /**
     * Schedules the erasure of what a moved account leaves here, in place of any it asked for itself.
     *
     * @param accountUuid The account.
     */
    public static void scheduleMoved(UUID accountUuid)
    {
        long now = System.currentTimeMillis();
        DatabaseConnection.update("REPLACE INTO account_erasures (account_uuid, erase_at, requested, session_uuid) VALUES (?, ?, ?, NULL)",
                accountUuid.toString(), now + Configuration.getLimitsConfiguration().get(ServerLimit.MOVED_RETENTION), now);
    }

    /**
     * Drops that erasure once the move was undone.
     *
     * @param accountUuid The account.
     */
    public static void unscheduleMoved(UUID accountUuid)
    {
        DatabaseConnection.update("DELETE FROM account_erasures WHERE account_uuid=?", accountUuid.toString());
    }

    /**
     * Schedules an account's erasure after the grace period, or returns the one already scheduled, and tells every
     * session of the account.
     *
     * @param account The account.
     * @param sessionUuid The session that asked.
     * @return When it is erased.
     */
    public static long schedule(AccountRow account, UUID sessionUuid)
    {
        long pending = pending(account.uuid());
        if(pending > 0)
        {
            return pending;
        }

        long now = System.currentTimeMillis();
        long eraseAt = now + ProtocolConstant.ERASE_GRACE.getValue();
        DatabaseConnection.update("INSERT INTO account_erasures (account_uuid, erase_at, requested, session_uuid) VALUES (?, ?, ?, ?)",
                account.uuid().toString(), eraseAt, now, sessionUuid.toString());
        EventJournal.publish(account.uuid(), EventType.SETTINGS_ERASE, Map.of("erase_at", eraseAt));
        // A host words nothing, so the category and erase_at say it and clients put it into words
        Notifications.notify(account.getAddress(), List.of(), TOPIC, NotificationCategory.ACCOUNT_ERASE, null, null, null, null,
                NotificationDetails.until(eraseAt));
        log.info("Erasure of {} ({}) scheduled for {}", account.getAddress(), account.uuid(), Instant.ofEpochMilli(eraseAt));
        return eraseAt;
    }

    /**
     * Cancels an account's scheduled erasure, unless its time came. The account may be going already then.
     *
     * @param account The account.
     * @return True if one was scheduled.
     */
    public static boolean cancel(AccountRow account)
    {
        boolean cancelled = DatabaseConnection.update("DELETE FROM account_erasures WHERE account_uuid=? AND erase_at>?", account.uuid().toString(), System.currentTimeMillis()) > 0;
        if(cancelled)
        {
            EventJournal.publish(account.uuid(), EventType.SETTINGS_ERASE, Map.of("erase_at", 0L));
            log.info("Erasure of {} ({}) cancelled", account.getAddress(), account.uuid());
        }

        return cancelled;
    }

    /**
     * Returns when an account's scheduled erasure happens.
     *
     * @param accountUuid The account.
     * @return The time, 0 when none is scheduled.
     */
    public static long pending(UUID accountUuid)
    {
        Long at = DatabaseConnection.queryOne("SELECT erase_at FROM account_erasures WHERE account_uuid=?", resultSet -> resultSet.getLong("erase_at"),
                accountUuid.toString());
        return at == null ? 0 : at;
    }

    /**
     * Erases every account whose grace period ended, holding its name, and what moved accounts left here once their
     * retention ended.
     *
     * @return The accounts erased.
     */
    public static int runDue()
    {
        List<UUID> due = DatabaseConnection.query("SELECT account_uuid FROM account_erasures WHERE erase_at<=?",
                resultSet -> UUID.fromString(resultSet.getString("account_uuid")), System.currentTimeMillis());
        int erased = 0;
        for(UUID uuid : due)
        {
            // Read again, since a move that arrived during the batch put the erasure off, and an undone one dropped it
            long at = pending(uuid);
            AccountRow account = AccountManager.getAccount(uuid);
            if(account == null || at == 0 || at > System.currentTimeMillis())
            {
                continue;
            }

            if(account.status() == AccountStatus.MOVED)
            {
                eraseMoved(account);
                log.info("Erased what {} ({}) left here when it moved", account.getAddress(), account.uuid());
                erased++;
                continue;
            }

            hold(account.getAddress());
            erase(account);
            log.info("Erased {} ({}) as it asked", account.getAddress(), account.uuid());
            erased++;
        }

        return erased;
    }

    /**
     * Holds an erased account's name for {@code erase_name_hold}.
     *
     * @param address The address.
     */
    public static void hold(PeerAddress address)
    {
        long until = System.currentTimeMillis() + ProtocolConstant.ERASE_NAME_HOLD.getValue();
        DatabaseConnection.update("REPLACE INTO name_holds (name_hash, until) VALUES (?, ?)", nameHash(address), until);
    }

    /**
     * Returns whether a name is held after its account's erasure.
     *
     * @param address The address.
     * @return True while it may not be registered.
     */
    public static boolean isHeld(PeerAddress address)
    {
        return DatabaseConnection.count("SELECT COUNT(*) FROM name_holds WHERE name_hash=? AND until>?", nameHash(address), System.currentTimeMillis()) > 0;
    }

    /**
     * Drops name holds that ended.
     *
     * @return The holds dropped.
     */
    public static int purgeHolds()
    {
        return DatabaseConnection.update("DELETE FROM name_holds WHERE until<=?", System.currentTimeMillis());
    }

    /**
     * Returns the hash an erased account's name is held under.
     *
     * @param address The account's address.
     * @return The hash of the address in lower case.
     */
    private static byte[] nameHash(PeerAddress address)
    {
        return Cryptography.hash(address.toString().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }
}
