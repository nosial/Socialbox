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
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.objects.inbox.NotificationDetails;
import net.nosial.socialbox.server.classes.Notifications;
import net.nosial.socialbox.server.classes.Notifier;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.server.classes.TransparencyLog;
import net.nosial.socialbox.server.classes.AccountErasure;
import net.nosial.socialbox.server.classes.MoveDelivery;
import net.nosial.socialbox.classes.AccountVerifier;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.cryptography.Transparency;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountLogPage;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.sync.RootLink;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.server.classes.Caches;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.EventJournal;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.AccountRow;
import com.github.benmanes.caffeine.cache.Cache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.ToLongFunction;

public final class AccountLogManager
{
    private static final long DAY = 86_400_000L;
    private static final Logger log = LoggerFactory.getLogger(AccountLogManager.class);
    private static final Cache<UUID, AccountState> CACHE = Caches.createIdle();

    /**
     * Returns the entries of an account's log after a position.
     *
     * @param accountUuid The account.
     * @param after The seq after which to start, -1 for the whole log.
     * @param limit The maximum number of entries.
     * @return The entries, oldest first.
     */
    public static List<AccountLogEntry> getEntries(UUID accountUuid, long after, int limit)
    {
        return DatabaseConnection.query("SELECT entry FROM account_log WHERE account_uuid=? AND seq>? ORDER BY seq LIMIT ?",
                resultSet -> Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("entry"), AccountLogEntry.class), accountUuid, after, limit);
    }

    /**
     * Returns the replayed state of an account's log.
     *
     * @param peer The account.
     * @return The state.
     */
    public static AccountState getState(AccountRow peer)
    {
        return CACHE.get(peer.uuid(), uuid -> AccountState.replay(peer.getAddress(), getEntries(uuid, -1, Integer.MAX_VALUE)));
    }

    /**
     * Verifies and appends entries without key boxes. See {@link #append(AccountRow, List, List, BiConsumer)}.
     *
     * @param peer The account.
     * @param entries The entries.
     * @param policy The policy check.
     * @return The new state.
     */
    public static AccountState append(AccountRow peer, List<AccountLogEntry> entries, BiConsumer<AccountState, AccountState> policy)
    {
        return append(peer, entries, List.of(), policy);
    }

    /**
     * Verifies and appends entries to an account's log, with the key boxes of a generation they start, under the
     * account's lock. A rotated account key becomes the account's key, revoked sessions are closed and the account's
     * sessions are told the log grew.
     *
     * @param peer The account.
     * @param entries The entries, which must follow the current head.
     * @param boxes The key boxes of the generation the entries start, empty if they start none.
     * @param policy Checks the change before it is stored, given the states before and after; throws to refuse it.
     * @return The new state.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID if an entry does not follow the log or is not signed by a
     *                            key allowed to sign it, or the boxes do not match the generation; with RATE_LIMITED
     *                            past the daily limits.
     */
    public static AccountState append(AccountRow peer, List<AccountLogEntry> entries, List<KeyBox> boxes, BiConsumer<AccountState, AccountState> policy)
    {
        return append(peer, entries, boxes, null, policy);
    }

    /**
     * Appends entries, with the key boxes and root chain link of a generation they start.
     *
     * @param peer The account.
     * @param entries The entries.
     * @param boxes The key boxes.
     * @param link The root chain link, null when no generation after the first starts.
     * @param policy Checks the change before it is stored.
     * @return The new state.
     */
    public static AccountState append(AccountRow peer, List<AccountLogEntry> entries, List<KeyBox> boxes, RootLink link,
                                      BiConsumer<AccountState, AccountState> policy)
    {
        AccountState state = DatabaseConnection.withPeerLock(peer.uuid(), () ->
        {
            AccountState current = getState(peer);
            AccountState updated = current.apply(entries);
            if(leaves(peer, updated))
            {
                checkBare(boxes, link);
            }
            else
            {
                checkCurrent(entries);
                checkBoxes(current, updated, entries, boxes);
                checkLink(updated, entries, link);
                checkRevocationHeads(peer, entries);
            }

            checkDailyLimits(peer.uuid(), entries.stream().filter(entry -> !entry.signer().equals(current.getAccountKey()) &&
                    !entry.signer().equals(updated.getAccountKey()) && !entry.signer().equals(current.getRecoveryKey())).toList());
            policy.accept(current, updated);
            warnOwner(peer, current, updated, entries);
            long now = System.currentTimeMillis();
            DatabaseConnection.transaction(() ->
            {
                storeEntries(peer.uuid(), entries, entry -> now, now);
                recordKeys(peer.uuid(), current, entries);
                if(!boxes.isEmpty())
                {
                    SessionKeyManager.storeBoxes(peer.uuid(), boxes);
                }

                storeLink(peer.uuid(), link);
            });

            // Cached only once committed, because a failed commit must not leave a head the database does not hold
            CACHE.invalidate(peer.uuid());
            DatabaseConnection.afterCommit(() ->
            {
                CACHE.put(peer.uuid(), updated);
                TransparencyLog.update(peer.getAddress(), updated.getHead());
            });
            if(!Objects.equals(updated.getAccountKey(), peer.accountKey()))
            {
                AccountManager.updateAccountKey(peer.uuid(), updated.getAccountKey());
            }

            settle(peer, updated);
            return updated;
        });

        entries.stream().filter(entry -> entry.type() == AccountLogEntryType.SESSION_REVOKE)
                .forEach(entry -> SessionManager.closeSessionsOfIdentity(entry.key()));
        if(entries.stream().anyMatch(entry -> entry.type() != AccountLogEntryType.GENESIS))
        {
            EventJournal.publish(peer.uuid(), EventType.ACCOUNT_LOG, state.getHead());
        }

        closeIfLeft(peer, state);
        return state;
    }

    /**
     * Replaces the tail of an account's log with a branch the recovery key signed, under the account's
     * lock. The replaced entries are kept in {@code account_log_void}; the sessions they added are closed. A branch that
     * undoes a move makes the account active here again, and the server the replaced entries moved it to is told.
     *
     * @param peer The account.
     * @param entries The overriding branch, starting at the seq of the first entry it replaces.
     * @param boxes The key boxes of the generation the branch starts.
     * @param link The root chain link, null when no generation after the first starts.
     * @param receipts The override receipts that came with the branch, for one that is late here.
     * @return The new state.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID unless the branch is a valid override within the window.
     */
    public static AccountState override(AccountRow peer, List<AccountLogEntry> entries, List<KeyBox> boxes, RootLink link, List<TransparencyProof> receipts)
    {
        List<TypedKey> voidSessions = new ArrayList<>();
        AtomicReference<PeerAddress> replacedHome = new AtomicReference<>();
        List<TransparencyProof> handed = new ArrayList<>();
        AccountState state = DatabaseConnection.withPeerLock(peer.uuid(), () ->
        {
            AccountState current = getState(peer);
            long fork = entries.getFirst().seq();
            if(fork < 1 || fork > current.getSeq())
            {
                throw invalid("An override starts at an entry the log holds, after the genesis");
            }

            AccountState prefix = AccountState.replay(peer.getAddress(), getEntries(peer.uuid(), -1, (int) fork));
            AccountState updated = prefix.apply(entries);
            if(AccountVerifier.resolve(current, updated) != AccountVerifier.Fork.RECOVERED)
            {
                throw invalid("The branch does not override the log: the recovery key replaces account key entries within the override window");
            }

            if(!leaves(peer, updated) || !Objects.equals(prefix.getRecoveryKey(), current.getRecoveryKey()))
            {
                long since = DatabaseConnection.count("SELECT created FROM account_log WHERE account_uuid=? AND seq=?", peer.uuid(), fork);
                if(since > 0 && System.currentTimeMillis() - since > ProtocolConstant.OVERRIDE_WINDOW.getValue())
                {
                    TransparencyProof receipt = findReceipt(peer, prefix, updated, receipts);
                    if(receipt == null)
                    {
                        throw invalid("The replaced entry is older than the override window, and no receipt shows that the recovery came in time");
                    }

                    handed.add(receipt);
                }
            }

            if(leaves(peer, updated))
            {
                checkBare(boxes, link);
            }
            else
            {
                checkCurrent(entries);
                checkBoxes(prefix, updated, entries, boxes);
                checkLink(updated, entries, link);
                checkSessionLimit(prefix, updated);
            }

            if(leaves(peer, current) && !current.getAddress().equals(updated.getAddress()))
            {
                replacedHome.set(current.getAddress());
            }

            List<AccountLogEntry> replaced = getEntries(peer.uuid(), fork - 1, Integer.MAX_VALUE);
            replaced.stream().filter(entry -> entry.type() == AccountLogEntryType.SESSION_ADD).forEach(entry -> voidSessions.add(entry.key()));
            warnOwner(peer, current, updated, entries);
            long now = System.currentTimeMillis();
            DatabaseConnection.transaction(() ->
            {
                DatabaseConnection.batch("INSERT INTO account_log_void (account_uuid, seq, entry, voided) VALUES (?, ?, ?, ?)", replaced.stream()
                        .map(entry -> new Object[]{peer.uuid().toString(), entry.seq(), Codec.encode(Encoding.MSGPACK, entry), now}).toList());
                DatabaseConnection.update("DELETE FROM account_log WHERE account_uuid=? AND seq>=?", peer.uuid(), fork);
                DatabaseConnection.update("DELETE FROM account_receipts WHERE account_uuid=? AND seq>=?", peer.uuid(), fork);
                storeReceipts(peer.uuid(), handed);
                DatabaseConnection.update("DELETE FROM root_chain WHERE account_uuid=? AND generation>?", peer.uuid(), prefix.getGenerations().size());
                storeEntries(peer.uuid(), entries, entry -> now, now);
                SessionKeyManager.recordKeys(peer.uuid(), List.of(), voidSessions);
                recordKeys(peer.uuid(), prefix, entries);
                if(!boxes.isEmpty())
                {
                    SessionKeyManager.storeBoxes(peer.uuid(), boxes);
                }

                storeLink(peer.uuid(), link);
            });

            CACHE.invalidate(peer.uuid());
            DatabaseConnection.afterCommit(() ->
            {
                CACHE.put(peer.uuid(), updated);
                TransparencyLog.update(peer.getAddress(), updated.getHead());
                if(prefix.getAddress().equals(peer.getAddress()))
                {
                    handed.add(makeReceipt(peer));
                }
            });
            if(!Objects.equals(updated.getAccountKey(), peer.accountKey()))
            {
                AccountManager.updateAccountKey(peer.uuid(), updated.getAccountKey());
            }

            settle(peer, updated);
            return updated;
        });

        log.info("The recovery key replaced entries of the log of {} ({}) from entry {}", peer.getAddress(), peer.uuid(), entries.getFirst().seq());
        voidSessions.forEach(SessionManager::closeSessionsOfIdentity);
        entries.stream().filter(entry -> entry.type() == AccountLogEntryType.SESSION_REVOKE)
                .forEach(entry -> SessionManager.closeSessionsOfIdentity(entry.key()));
        EventJournal.publish(peer.uuid(), EventType.ACCOUNT_LOG, state.getHead());
        closeIfLeft(peer, state);
        if(replacedHome.get() != null)
        {
            MoveDelivery.queue(replacedHome.get(), entries, handed);
        }

        return state;
    }

    /**
     * Takes entries whose signatures alone prove that an account moved away or was recovered, from anyone, since the
     * account may have no session here anymore. Entries the log already holds are skipped, so the same entries may come again.
     *
     * @param address The account's address here.
     * @param entries The entries, ending in a move away from here or starting with one the recovery key signed.
     * @param boxes The key boxes of the generation they start, when the account stays here.
     * @param link Its root chain link, may be null.
     * @param receipts The override receipts of the log.
     * @return The head of the last entry, never a later one, which would show the caller that the account is in use.
     * @throws SocialboxException With PEER_NOT_FOUND unless the entries follow an entry of the account's log, so nobody
     *                            learns of an account this way; with ACCOUNT_LOG_INVALID if they are refused.
     */
    public static AccountLogHead prove(PeerAddress address, List<AccountLogEntry> entries, List<KeyBox> boxes, RootLink link, List<TransparencyProof> receipts)
    {
        AccountRow peer = ServerIdentity.isLocal(address) ? AccountManager.getAccountByUsername(address.username()) : null;
        if(peer == null || entries.isEmpty() || entries.stream().anyMatch(entry -> entry == null || !entry.isWellFormed()))
        {
            throw unknown();
        }

        AccountState current = getState(peer);
        if(peer.status() == AccountStatus.PENDING && (current.isEmpty() || leaves(peer, current)))
        {
            // Only a pending account whose whole imported log is in has shown that the name is its own
            throw unknown();
        }

        int held = 0;
        while(held < entries.size() && current.extendsHead(entries.get(held).seq(), entries.get(held).hash()))
        {
            held++;
        }

        if(held == entries.size())
        {
            return new AccountLogHead(entries.getLast().seq(), entries.getLast().hash());
        }

        List<AccountLogEntry> added = entries.subList(held, entries.size());
        AccountLogEntry first = added.getFirst();
        if(!current.extendsHead(first.seq() - 1, first.prev()))
        {
            throw unknown();
        }

        if(first.seq() <= current.getSeq())
        {
            return override(peer, added, boxes, link, receipts).getHead();
        }

        if(!first.signer().equals(current.getRecoveryKey()) && added.getLast().type() != AccountLogEntryType.MOVE)
        {
            throw invalid("Without a session of the account, only a move or entries the recovery key signed are taken");
        }

        return append(peer, added, boxes, link, AccountLogManager::checkSessionLimit).getHead();
    }

    /**
     * Refuses a change that adds sessions past the account's limit. An account already past it may still change.
     *
     * @param before The state before the change.
     * @param after The state after it.
     * @throws SocialboxException With SESSION_LIMIT_REACHED.
     */
    public static void checkSessionLimit(AccountState before, AccountState after)
    {
        int maxSessions = ProtocolConstant.ACCOUNT_MAX_SESSIONS.getInt();
        if(after.countActiveSessions() > Math.max(maxSessions, before.countActiveSessions()))
        {
            throw new SocialboxException(StandardError.SESSION_LIMIT_REACHED, "The account reached its maximum number of sessions");
        }
    }

    /**
     * Warns the owner of an account before entries take effect that the recovery key signed, or that change who controls the account.
     * What the recovery key signed, or what takes the account away, is put into the mailbox at once, since sessions may close right after.
     *
     * @param peer The account.
     * @param before The state before the change.
     * @param after The state after it.
     * @param entries The entries.
     */
    private static void warnOwner(AccountRow peer, AccountState before, AccountState after, List<AccountLogEntry> entries)
    {
        boolean recovery = entries.stream().anyMatch(entry -> after.getMarks().get((int) entry.seq()).recovery());
        // The recovery key can undo what the account key changed, except for the first recovery key, which belongs to the registration
        boolean undoable = entries.stream().anyMatch(entry -> entry.seq() > 1 && (entry.type() == AccountLogEntryType.RECOVERY_KEY_SET ||
                entry.type() == AccountLogEntryType.MOVE) && !after.getMarks().get((int) entry.seq()).recovery());
        if(!recovery && !undoable)
        {
            return;
        }

        NotificationDetails details = NotificationDetails.until(undoable ? System.currentTimeMillis() + ProtocolConstant.OVERRIDE_WINDOW.getValue() : 0);
        if(!leaves(peer, before) && (recovery || leaves(peer, after)))
        {
            Notifier.warn(peer.getAddress(), NotificationCategory.ACCOUNT_RECOVERY, details);
            return;
        }

        DatabaseConnection.afterCommit(() -> Notifications.notify(peer.getAddress(), List.of(), NotificationCategory.ACCOUNT_RECOVERY.getName(),
                NotificationCategory.ACCOUNT_RECOVERY, null, null, null, null, details));
    }

    /**
     * Returns the override receipts that name entries of a page of an account's log.
     *
     * @param accountUuid The account.
     * @param entries The page.
     * @return The newest receipts, oldest first.
     */
    public static List<TransparencyProof> getReceipts(UUID accountUuid, List<AccountLogEntry> entries)
    {
        return entries.isEmpty() ? List.of() : DatabaseConnection.query("""
                SELECT receipt
                FROM account_receipts
                WHERE account_uuid=? AND seq BETWEEN ? AND ?
                ORDER BY seq DESC LIMIT ?
                """, resultSet -> Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("receipt"), TransparencyProof.class), accountUuid,
                entries.getFirst().seq(), entries.getLast().seq(), AccountLogPage.MAX_RECEIPTS).reversed();
    }

    /**
     * Makes the receipts this server owes. It makes one right after it takes an override, so one is missing only
     * when the server stopped in between.
     */
    public static void completeReceipts()
    {
        record Fork(String account, long seq)
        {
        }

        for(Fork fork : DatabaseConnection.query("""
                SELECT v.account_uuid, MIN(v.seq) AS fork
                FROM account_log_void v
                WHERE v.voided=(SELECT MAX(w.voided) FROM account_log_void w WHERE w.account_uuid=v.account_uuid)
                GROUP BY v.account_uuid
                """, resultSet -> new Fork(resultSet.getString("account_uuid"), resultSet.getLong("fork"))))
        {
            AccountRow peer = AccountManager.getAccount(UUID.fromString(fork.account()));
            if(peer != null && peer.getAddress().equals(getState(peer).getAddressAt(fork.seq() - 1)) &&
                    DatabaseConnection.count("SELECT COUNT(*) FROM account_receipts WHERE account_uuid=? AND seq>=?", fork.account(), fork.seq()) == 0)
            {
                makeReceipt(peer);
            }
        }
    }

    /**
     * Creates a transparency proof receipt for the given peer and stores it.
     *
     * @param peer the account row representing the peer for which the receipt is created
     * @return the transparency proof receipt generated for the given peer
     */
    private static TransparencyProof makeReceipt(AccountRow peer)
    {
        TransparencyProof receipt = TransparencyLog.prove(peer.getAddress(), 0);
        storeReceipts(peer.uuid(), List.of(receipt));
        return receipt;
    }

    /**
     * Appends entries to an account's stored log.
     *
     * @param accountUuid The account.
     * @param entries The entries.
     * @param created Returns the time an entry counts from (ms).
     * @param arrived When the entries arrived (ms).
     */
    private static void storeEntries(UUID accountUuid, List<AccountLogEntry> entries, ToLongFunction<AccountLogEntry> created, long arrived)
    {
        DatabaseConnection.batch("INSERT INTO account_log (account_uuid, seq, type, entry, created, arrived) VALUES (?, ?, ?, ?, ?, ?)", entries.stream()
                .map(entry -> new Object[]{accountUuid, entry.seq(), entry.type(), Codec.encode(Encoding.MSGPACK, entry), created.applyAsLong(entry), arrived}).toList());
    }

    /**
     * Stores a list of transparency proof receipts associated with a specific account UUID in the database.
     * This method ensures that duplicate entries are ignored during the insertion process.
     *
     * @param accountUuid the unique identifier of the account to which the receipts are associated
     * @param receipts the list of transparency proof receipts to be stored in the database
     */
    private static void storeReceipts(UUID accountUuid, List<TransparencyProof> receipts)
    {
        for(TransparencyProof receipt : receipts)
        {
            DatabaseConnection.update("INSERT IGNORE INTO account_receipts (account_uuid, seq, receipt) VALUES (?, ?, ?)", accountUuid, receipt.seq(),
                    Codec.encode(Encoding.MSGPACK, receipt));
        }
    }

    /**
     * Determines whether the given receipt is associated with the provided account state.
     *
     * @param state The account state to be evaluated against the receipt.
     * @param receipt The transparency proof receipt to be checked.
     * @return {@code true} if the receipt is valid for the given account state, {@code false} otherwise.
     */
    private static boolean isReceiptOf(AccountState state, TransparencyProof receipt)
    {
        return receipt != null && receipt.head() != null && state.extendsHead(receipt.seq(), receipt.hash()) && state.getAddresses().stream().anyMatch(held ->
                held.address().domain().equals(receipt.head().domain()) && Transparency.verify(receipt, held.address(), 0, null));
    }

    /**
     * Finds and returns a transparency proof receipt for a given account update.
     *
     * @param peer the account row representing the account for which the receipt is being searched.
     * @param prefix the account state before the update.
     * @param updated the account state after the update.
     * @param receipts the list of available transparency proof receipts to search through.
     * @return the first valid transparency proof receipt that matches the criteria, or null if none is found.
     */
    private static TransparencyProof findReceipt(AccountRow peer, AccountState prefix, AccountState updated, List<TransparencyProof> receipts)
    {
        String home = prefix.getAddress().domain();
        if(receipts.isEmpty() || home.equals(ServerIdentity.getDomain()))
        {
            return null;
        }

        long fork = prefix.getSeq() + 1;
        long latest = DatabaseConnection.count("SELECT arrived FROM account_log WHERE account_uuid=? AND seq=?", peer.uuid(), fork) +
                ProtocolConstant.OVERRIDE_WINDOW.getValue();
        return receipts.stream().filter(receipt -> Transparency.verifyReceipt(receipt, updated, fork, latest) &&
                Federation.getResolver().wasTrustedKey(home, receipt.head().hostKey(), receipt.head().time())).findFirst().orElse(null);
    }

    /**
     * Creates and returns a new instance of SocialboxException that indicates
     * the peer was not found.
     *
     * @return a SocialboxException with the error code PEER_NOT_FOUND and
     *         a message indicating that the peer does not exist.
     */
    private static SocialboxException unknown()
    {
        return new SocialboxException(StandardError.PEER_NOT_FOUND, "The peer does not exist");
    }

    /**
     * Takes in a page of the log of an account moving here, under the account's lock. History needs no
     * key boxes; the boxes and link, when given, belong to a generation the page ends with.
     *
     * @param peer The pending account.
     * @param entries The entries, following what was taken in so far.
     * @param boxes The key boxes of the generation the page ends with, may be empty.
     * @param link Its root chain link, may be null.
     * @param receipts The override receipts of the log. Whoever reads the log checks who signed them.
     * @param policy Checks the state before it is stored, given the states before and after; throws to refuse it.
     * @return The new state.
     */
    public static AccountState importLog(AccountRow peer, List<AccountLogEntry> entries, List<KeyBox> boxes, RootLink link, List<TransparencyProof> receipts,
                                          BiConsumer<AccountState, AccountState> policy)
    {
        return DatabaseConnection.withPeerLock(peer.uuid(), () ->
        {
            AccountState current = getState(peer);
            AccountState updated = current.apply(entries);
            if(!boxes.isEmpty() || link != null)
            {
                AccountState before = current.apply(entries.subList(0, entries.size() - 1));
                checkBoxes(before, updated, List.of(entries.getLast()), boxes);
                checkLink(updated, List.of(entries.getLast()), link);
            }

            policy.accept(current, updated);
            long now = System.currentTimeMillis();
            DatabaseConnection.transaction(() ->
            {
                // History keeps its signed times, so moving here does not let a recovery key that was replaced long ago undo it
                storeEntries(peer.uuid(), entries, entry -> Math.min(now, entry.time()), now);
                storeReceipts(peer.uuid(), receipts.stream().filter(receipt -> isReceiptOf(updated, receipt)).toList());
                recordKeys(peer.uuid(), current, entries);
                if(!boxes.isEmpty())
                {
                    SessionKeyManager.storeBoxes(peer.uuid(), boxes);
                }

                storeLink(peer.uuid(), link);
            });

            CACHE.invalidate(peer.uuid());
            DatabaseConnection.afterCommit(() ->
            {
                CACHE.put(peer.uuid(), updated);
                if(ServerIdentity.isLocal(updated.getAddress()))
                {
                    TransparencyLog.update(peer.getAddress(), updated.getHead());
                }
            });

            return updated;
        });
    }

    /**
     * Makes an account's status follow its log. An account whose log moved away, active or still registering, becomes
     * MOVED and what it left here is erased later; one whose move was undone becomes ACTIVE again. A disabled account stays disabled, so moving
     * away and back lifts nothing an administrator set.
     *
     * @param peer The account.
     * @param state The replayed account state.
     */
    public static void settle(AccountRow peer, AccountState state)
    {
        AccountStatus status = AccountManager.getAccount(peer.uuid()).status();
        if(leaves(peer, state) && (status == AccountStatus.ACTIVE || status == AccountStatus.PENDING))
        {
            AccountManager.updateStatus(peer.uuid(), AccountStatus.MOVED);
            Administrators.forget(peer.uuid());
            AccountErasure.scheduleMoved(peer.uuid());
            log.info("{} ({}) moved to {}", peer.getAddress(), peer.uuid(), state.getAddress());
        }
        else if(!leaves(peer, state) && status == AccountStatus.MOVED)
        {
            AccountManager.updateStatus(peer.uuid(), AccountStatus.ACTIVE);
            AccountErasure.unscheduleMoved(peer.uuid());
            log.info("The move of {} ({}) was undone", peer.getAddress(), peer.uuid());
        }
    }

    /**
     * Closes all sessions of the specified account if the account is considered left.
     *
     * @param peer the account row representing the account to check and potentially close sessions for
     * @param state the current state of the account used to determine if the account is left
     */
    private static void closeIfLeft(AccountRow peer, AccountState state)
    {
        if(leaves(peer, state))
        {
            SessionManager.closeSessionsOfAccount(peer.uuid());
        }
    }

    /**
     * Determines whether the given account state is not empty and has an address
     * that is different from the peer's account address.
     *
     * @param peer the account row representing the peer
     * @param state the account state to be evaluated
     * @return true if the account state is not empty and the address is different from the peer's address; false otherwise
     */
    private static boolean leaves(AccountRow peer, AccountState state)
    {
        return !state.isEmpty() && !state.getAddress().equals(peer.getAddress());
    }

    /**
     * Validates that the list of key boxes is empty and the link is null. Throws an exception if either condition is
     * not met, indicating that moving the account requires no key boxes.
     *
     * @param boxes the list of KeyBox objects to be checked
     * @param link the RootLink object to be checked
     */
    private static void checkBare(List<KeyBox> boxes, RootLink link)
    {
        if(!boxes.isEmpty() || link != null)
        {
            throw invalid("Entries that move the account away come without key boxes");
        }
    }

    /**
     * Verifies that each session revocation entry was created against the account's current relationship list heads.
     * Refuses revocations whose block or revocation heads no longer match the stored heads, preventing a session from
     * being revoked against stale relationship state.
     *
     * @param peer The account whose current relationship heads are checked.
     * @param entries The log entries to inspect for session revocations.
     * @throws SocialboxException With CONFLICT if a session revocation entry refers to stale relationship heads.
     */
    private static void checkRevocationHeads(AccountRow peer, List<AccountLogEntry> entries)
    {
        for(AccountLogEntry entry : entries)
        {
            if(entry.type() == AccountLogEntryType.SESSION_REVOKE && (!RelationshipManager.sameHead(entry.blocksHead(), RelationshipManager.getHead(peer, true)) ||
                    !RelationshipManager.sameHead(entry.revocationsHead(), RelationshipManager.getHead(peer, false))))
            {
                throw new SocialboxException(StandardError.CONFLICT, "The relationship lists moved on: revoke the session at their current heads");
            }
        }
    }

    /**
     * Validates the key boxes supplied for account log entries that may start a new generation. Ensures that key boxes
     * are present only when a generation entry is created, that at most one generation is started per call, and that the
     * generation entry is the final log entry. Also verifies that account key rotation and session revocation are
     * accompanied by a new generation when required.
     *
     * @param before the account state before applying the log entries
     * @param after the account state after applying the log entries
     * @param entries the account log entries being validated
     * @param boxes the key boxes supplied for the new generation
     * @throws IllegalArgumentException if the key boxes or generation-related log entries are invalid
     */
    private static void checkBoxes(AccountState before, AccountState after, List<AccountLogEntry> entries, List<KeyBox> boxes)
    {
        long generations = entries.stream().filter(entry -> entry.type() == AccountLogEntryType.GENERATION).count();
        boolean rotates = entries.stream().anyMatch(entry -> entry.type() == AccountLogEntryType.ACCOUNT_KEY_ROTATE);
        boolean revokes = entries.stream().anyMatch(entry -> entry.type() == AccountLogEntryType.SESSION_REVOKE);
        if(generations == 0)
        {
            if(!boxes.isEmpty())
            {
                throw invalid("Key boxes can only come with a new generation");
            }

            if(rotates && !before.getGenerations().isEmpty())
            {
                throw invalid("Rotating the account key needs a new generation sealed to the new account kex key");
            }

            // Otherwise the revoked session would keep reading everything sealed afterwards
            if(revokes && !before.getGenerations().isEmpty())
            {
                throw invalid("Revoking a session needs a new generation without it");
            }

            return;
        }

        if(generations > 1 || entries.getLast().type() != AccountLogEntryType.GENERATION)
        {
            throw invalid("A call may start one generation, as its last entry");
        }

        Generation generation = after.getCurrentGeneration();
        Set<TypedKey> expected = new HashSet<>(generation.members());
        expected.add(after.getAccountKexKey());
        Set<TypedKey> received = new HashSet<>();
        int length = SyncCryptography.keyBoxLength(generation.number());
        for(KeyBox box : boxes)
        {
            if(box == null || box.recipient() == null || !received.add(box.recipient()) || box.generation() != generation.number() ||
                    box.box() == null || !box.box().isWellFormed() || !after.getOrigin().equals(box.box().recipient()) ||
                    box.box().wrappedKey().length != length)
            {
                throw invalid("Malformed key box");
            }
        }

        if(!received.equals(expected))
        {
            throw invalid("A generation needs one key box per included session and one for the account kex key");
        }
    }

    /**
     * Validates that the root chain link is present only when required and that it matches the generation state after
     * applying the supplied log entries.
     *
     * A root chain link is invalid when no new generation starts, or when the account has fewer than two generations.
     * For every generation after the first, a root chain link must be present, must refer to the current generation
     * number, and must contain a sealed value of the expected length.
     *
     * @param after the account state after applying the log entries
     * @param entries the account log entries being validated
     * @param link the root chain link to validate, or null when no link is supplied
     * @throws RuntimeException if the root chain link is missing, unexpected, or invalid
     */
    private static void checkLink(AccountState after, List<AccountLogEntry> entries, RootLink link)
    {
        boolean starts = entries.stream().anyMatch(entry -> entry.type() == AccountLogEntryType.GENERATION);
        long number = after.getGenerations().size();
        if(!starts || number < 2)
        {
            if(link != null)
            {
                throw invalid("A root chain link only comes with a generation after the first");
            }

            return;
        }

        if(link == null || link.generation() != number || link.sealed() == null ||
                link.sealed().length != SyncCryptography.ROOT_SECRET_LENGTH + Cryptography.SEAL_OVERHEAD || link.heads() == null ||
                !SyncCryptography.isWellFormedSealedValue(link.heads().length, SyncCryptography.MAX_HEADS_LENGTH))
        {
            throw invalid("A generation after the first needs its root chain link with the sync heads");
        }
    }

    /**
     * Stores a link in the root_chain table of the database. If a link with the same account UUID
     * already exists, it updates the sealed and heads values.
     *
     * @param accountUuid the unique identifier of the account associated with the link
     * @param link the RootLink object containing the generation, sealed status, and heads data to be stored
     */
    private static void storeLink(UUID accountUuid, RootLink link)
    {
        if(link != null)
        {
            DatabaseConnection.update("""
                    INSERT INTO root_chain (account_uuid, generation, sealed, heads)
                    VALUES (?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE sealed=VALUES(sealed), heads=VALUES(heads)
                    """, accountUuid, link.generation(), link.sealed(), link.heads());
        }
    }

    /**
     * Returns an account's root chain.
     *
     * @param accountUuid The account.
     * @return The links, newest first. Only the newest has its sync heads, since they replace older ones.
     */
    public static List<RootLink> getChain(UUID accountUuid)
    {
        return DatabaseConnection.query("""
                SELECT generation, sealed, IF(generation=MAX(generation) OVER (), heads, NULL) AS heads
                FROM root_chain
                WHERE account_uuid=?
                ORDER BY generation DESC
                """, resultSet -> new RootLink(resultSet.getLong("generation"), resultSet.getBytes("sealed"), resultSet.getBytes("heads")), accountUuid);
    }

    /**
     * Verifies that all non-genesis account log entries were created within the configured maximum clock skew
     * relative to the current system time.
     *
     * @param entries the account log entries to validate
     * @throws RuntimeException if any non-genesis entry timestamp is outside the allowed clock skew
     */
    private static void checkCurrent(List<AccountLogEntry> entries)
    {
        long skew = Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_CLOCK_SKEW);
        long now = System.currentTimeMillis();
        if(entries.stream().anyMatch(entry -> entry.type() != AccountLogEntryType.GENESIS && Math.abs(now - entry.time()) > skew))
        {
            throw invalid("Log entries are taken only within the clock skew of when they are appended");
        }
    }

    /**
     * Checks whether appending the supplied account log entries would exceed the account's daily limits.
     *
     * Genesis-only batches and empty batches are ignored. The check compares the number of submitted entries
     * and generation entries against the recent account log entries stored for the account within the daily
     * cutoff window.
     *
     * @param accountUuid the UUID of the account whose limits are being checked
     * @param entries the account log entries proposed for appending
     * @throws SocialboxException if appending the entries would exceed the configured daily log entry limit
     *         or generation limit
     */
    private static void checkDailyLimits(UUID accountUuid, List<AccountLogEntry> entries)
    {
        if(entries.isEmpty() || entries.stream().allMatch(entry -> entry.type() == AccountLogEntryType.GENESIS))
        {
            return;
        }

        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        long cutoff = System.currentTimeMillis() - DAY;
        long recent = DatabaseConnection.count("SELECT COUNT(*) FROM account_log WHERE account_uuid=? AND created>?", accountUuid, cutoff);
        if(recent + entries.size() > limits.get(ServerLimit.MAX_LOG_ENTRIES_PER_DAY))
        {
            throw new SocialboxException(StandardError.RATE_LIMITED, "The account appended too many log entries today",
                    Map.of(SocialboxException.RETRY_AFTER, 3600));
        }

        long generations = entries.stream().filter(entry -> entry.type() == AccountLogEntryType.GENERATION).count();
        if(generations > 0)
        {
            long recentGenerations = DatabaseConnection.count("SELECT COUNT(*) FROM account_log WHERE account_uuid=? AND type=? AND created>?", accountUuid,
                    AccountLogEntryType.GENERATION, cutoff);
            if(recentGenerations + generations > limits.get(ServerLimit.MAX_GENERATIONS_PER_DAY))
            {
                throw new SocialboxException(StandardError.RATE_LIMITED, "The account started too many generations today",
                        Map.of(SocialboxException.RETRY_AFTER, 3600));
            }
        }
    }

    /**
     * Records key additions and removals for the specified account based on the provided account log entries.
     * Tracks generated account key exchange keys, added session keys, revoked session keys, and account key
     * rotations, then forwards the collected changes to the session key manager.
     *
     * @param accountUuid the unique identifier of the account whose keys are being recorded
     * @param before the account state before applying the log entries, used to determine the current account key
     * @param entries the account log entries to inspect for key additions, removals, and rotations
     */
    private static void recordKeys(UUID accountUuid, AccountState before, List<AccountLogEntry> entries)
    {
        List<TypedKey> added = new ArrayList<>();
        List<TypedKey> removed = new ArrayList<>();
        TypedKey accountKex = before.getAccountKexKey();
        for(AccountLogEntry entry : entries)
        {
            switch(entry.type())
            {
                case GENESIS -> added.add(entry.kexKey());
                case SESSION_ADD -> added.add(entry.key());
                case SESSION_REVOKE -> removed.add(entry.key());
                case ACCOUNT_KEY_ROTATE ->
                {
                    if(accountKex != null)
                    {
                        removed.add(accountKex);
                    }

                    added.add(entry.kexKey());
                    accountKex = entry.kexKey();
                }
                case GENERATION ->
                {
                }
            }
        }

        SessionKeyManager.recordKeys(accountUuid, added, removed);
    }

    /**
     * Forgets the cached state of an account, e.g. after it was deleted.
     *
     * @param accountUuid The account.
     */
    public static void invalidate(UUID accountUuid)
    {
        CACHE.invalidate(accountUuid);
    }

    /**
     * Creates a {@link SocialboxException} indicating an invalid account log error with the specified message.
     *
     * @param message the detail message for the exception
     * @return a {@link SocialboxException} with the account log invalid error code and provided message
     */
    private static SocialboxException invalid(String message)
    {
        return new SocialboxException(StandardError.ACCOUNT_LOG_INVALID, message);
    }
}
