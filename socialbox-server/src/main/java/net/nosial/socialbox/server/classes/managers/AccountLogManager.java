package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.server.classes.TransparencyLog;
import net.nosial.socialbox.classes.AccountVerifier;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.sync.RootLink;
import net.nosial.socialbox.server.classes.Caches;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.EventJournal;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.AccountRow;
import com.github.benmanes.caffeine.cache.Cache;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

public final class AccountLogManager
{
    private static final long DAY = 86_400_000L;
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
                resultSet -> Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("entry"), AccountLogEntry.class), accountUuid.toString(), after, limit);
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
            checkCurrent(entries);
            AccountState updated = current.apply(entries);
            checkBoxes(current, updated, entries, boxes);
            checkLink(updated, entries, link);
            checkDailyLimits(peer.uuid(), entries.stream().filter(entry -> !entry.signer().equals(current.getAccountKey()) &&
                    !entry.signer().equals(updated.getAccountKey())).toList());
            checkRevocationHeads(peer, entries);
            policy.accept(current, updated);
            long now = System.currentTimeMillis();
            DatabaseConnection.transaction(() ->
            {
                DatabaseConnection.batch("INSERT INTO account_log (account_uuid, seq, type, entry, created) VALUES (?, ?, ?, ?, ?)", entries.stream()
                        .map(entry -> new Object[]{peer.uuid().toString(), entry.seq(), entry.type(), Codec.encode(Encoding.MSGPACK, entry), now}).toList());

                recordKeys(peer.uuid(), current, entries);
                if(!boxes.isEmpty())
                {
                    SessionKeyManager.storeBoxes(peer.uuid(), boxes);
                }

                if(link != null)
                {
                    DatabaseConnection.update("INSERT INTO root_chain (account_uuid, generation, sealed) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE " +
                            "sealed=VALUES(sealed)", peer.uuid().toString(), link.generation(), link.sealed());
                }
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

            return updated;
        });

        entries.stream().filter(entry -> entry.type() == AccountLogEntryType.SESSION_REVOKE)
                .forEach(entry -> SessionManager.closeSessionsOfIdentity(entry.key()));
        if(entries.stream().anyMatch(entry -> entry.type() != AccountLogEntryType.GENESIS))
        {
            EventJournal.publish(peer.uuid(), EventType.ACCOUNT_LOG, state.getHead());
        }

        markMoved(peer, state);
        return state;
    }

    /**
     * Replaces the tail of an account's log with a branch the recovery key signed, under the account's
     * lock. The replaced entries are kept in {@code account_log_void}; the sessions they added are closed.
     *
     * @param peer The account.
     * @param entries The overriding branch, starting at the seq of the first entry it replaces.
     * @param boxes The key boxes of the generation the branch starts.
     * @param link The root chain link, null when no generation after the first starts.
     * @return The new state.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID unless the branch is a valid override within the window.
     */
    public static AccountState override(AccountRow peer, List<AccountLogEntry> entries, List<KeyBox> boxes, RootLink link)
    {
        List<TypedKey> voidSessions = new ArrayList<>();
        AccountState state = DatabaseConnection.withPeerLock(peer.uuid(), () ->
        {
            AccountState current = getState(peer);
            long fork = entries.getFirst().seq();
            if(fork < 1 || fork > current.getSeq())
            {
                throw invalid("An override starts at an entry the log holds, after the genesis");
            }

            checkCurrent(entries);
            AccountState prefix = AccountState.replay(peer.getAddress(), getEntries(peer.uuid(), -1, (int) fork));
            AccountState updated = prefix.apply(entries);
            if(AccountVerifier.resolve(current, updated) != AccountVerifier.Fork.RECOVERED)
            {
                throw invalid("The branch does not override the log: the recovery key replaces account key entries within the override window");
            }

            // Signed times are the signers' word, so the window runs from when this server stored the replaced entry
            long stored = DatabaseConnection.count("SELECT created FROM account_log WHERE account_uuid=? AND seq=?", peer.uuid().toString(), fork);
            if(stored > 0 && System.currentTimeMillis() - stored > ProtocolConstant.OVERRIDE_WINDOW.getValue())
            {
                throw invalid("The replaced entry was stored here longer ago than the override window");
            }

            checkBoxes(prefix, updated, entries, boxes);
            checkLink(updated, entries, link);
            List<AccountLogEntry> replaced = getEntries(peer.uuid(), fork - 1, Integer.MAX_VALUE);
            replaced.stream().filter(entry -> entry.type() == AccountLogEntryType.SESSION_ADD).forEach(entry -> voidSessions.add(entry.key()));
            long now = System.currentTimeMillis();
            DatabaseConnection.transaction(() ->
            {
                DatabaseConnection.batch("INSERT INTO account_log_void (account_uuid, seq, entry, voided) VALUES (?, ?, ?, ?)", replaced.stream()
                        .map(entry -> new Object[]{peer.uuid().toString(), entry.seq(), Codec.encode(Encoding.MSGPACK, entry), now}).toList());
                DatabaseConnection.update("DELETE FROM account_log WHERE account_uuid=? AND seq>=?", peer.uuid().toString(), fork);
                DatabaseConnection.batch("INSERT INTO account_log (account_uuid, seq, type, entry, created) VALUES (?, ?, ?, ?, ?)", entries.stream()
                        .map(entry -> new Object[]{peer.uuid().toString(), entry.seq(), entry.type(), Codec.encode(Encoding.MSGPACK, entry), now}).toList());
                SessionKeyManager.recordKeys(peer.uuid(), List.of(), voidSessions);
                recordKeys(peer.uuid(), prefix, entries);
                if(!boxes.isEmpty())
                {
                    SessionKeyManager.storeBoxes(peer.uuid(), boxes);
                }

                if(link != null)
                {
                    DatabaseConnection.update("INSERT INTO root_chain (account_uuid, generation, sealed) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE " +
                            "sealed=VALUES(sealed)", peer.uuid().toString(), link.generation(), link.sealed());
                }
            });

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

            return updated;
        });

        voidSessions.forEach(SessionManager::closeSessionsOfIdentity);
        entries.stream().filter(entry -> entry.type() == AccountLogEntryType.SESSION_REVOKE)
                .forEach(entry -> SessionManager.closeSessionsOfIdentity(entry.key()));
        EventJournal.publish(peer.uuid(), EventType.ACCOUNT_LOG, state.getHead());
        markMoved(peer, state);
        return state;
    }

    /**
     * Takes in a page of the log of an account moving here, under the account's lock. History needs no
     * key boxes; the boxes and link, when given, belong to a generation the page ends with.
     *
     * @param peer The pending account.
     * @param entries The entries, following what was taken in so far.
     * @param boxes The key boxes of the generation the page ends with, may be empty.
     * @param link Its root chain link, may be null.
     * @param policy Checks the state before it is stored, given the states before and after; throws to refuse it.
     * @return The new state.
     */
    public static AccountState importLog(AccountRow peer, List<AccountLogEntry> entries, List<KeyBox> boxes, RootLink link, BiConsumer<AccountState, AccountState> policy)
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
                DatabaseConnection.batch("INSERT INTO account_log (account_uuid, seq, type, entry, created) VALUES (?, ?, ?, ?, ?)", entries.stream()
                        .map(entry -> new Object[]{peer.uuid().toString(), entry.seq(), entry.type(), Codec.encode(Encoding.MSGPACK, entry), now}).toList());
                recordKeys(peer.uuid(), current, entries);
                if(!boxes.isEmpty())
                {
                    SessionKeyManager.storeBoxes(peer.uuid(), boxes);
                }

                if(link != null)
                {
                    DatabaseConnection.update("INSERT INTO root_chain (account_uuid, generation, sealed) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE " +
                            "sealed=VALUES(sealed)", peer.uuid().toString(), link.generation(), link.sealed());
                }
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
     * Marks the account as moved and closes its sessions when the replayed state points to a non-local address.
     * Does nothing if the account is already marked as moved or still belongs to this server.
     *
     * @param peer The account row to update.
     * @param state The replayed account state whose address determines whether the account moved away.
     */
    private static void markMoved(AccountRow peer, AccountState state)
    {
        if(peer.status() != AccountStatus.MOVED && !ServerIdentity.isLocal(state.getAddress()))
        {
            AccountManager.updateStatus(peer.uuid(), AccountStatus.MOVED);
            SessionManager.closeSessionsOfAccount(peer.uuid());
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
                    box.box() == null || !box.box().isWellFormed() || !after.getAddress().equals(box.box().recipient()) ||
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

        if(link == null || link.generation() != number || link.sealed() == null || link.sealed().length != SyncCryptography.ROOT_SECRET_LENGTH + Cryptography.SEAL_OVERHEAD)
        {
            throw invalid("A generation after the first needs its root chain link");
        }
    }

    /**
     * Returns an account's root chain.
     *
     * @param accountUuid The account.
     * @return The links, newest first.
     */
    public static List<RootLink> getChain(UUID accountUuid)
    {
        return DatabaseConnection.query("SELECT generation, sealed FROM root_chain WHERE account_uuid=? ORDER BY generation DESC", resultSet ->
                new RootLink(resultSet.getLong("generation"), resultSet.getBytes("sealed")), accountUuid.toString());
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
        // Entries signed by the account key are left out by the caller, so a stolen session cannot use up the limits and hold off its own revocation
        if(entries.isEmpty() || entries.stream().allMatch(entry -> entry.type() == AccountLogEntryType.GENESIS))
        {
            return;
        }

        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        long cutoff = System.currentTimeMillis() - DAY;
        long recent = DatabaseConnection.count("SELECT COUNT(*) FROM account_log WHERE account_uuid=? AND created>?", accountUuid.toString(), cutoff);
        if(recent + entries.size() > limits.get(ServerLimit.MAX_LOG_ENTRIES_PER_DAY))
        {
            throw new SocialboxException(StandardError.RATE_LIMITED, "The account appended too many log entries today",
                    Map.of(SocialboxException.RETRY_AFTER, 3600));
        }

        long generations = entries.stream().filter(entry -> entry.type() == AccountLogEntryType.GENERATION).count();
        if(generations > 0)
        {
            long recentGenerations = DatabaseConnection.count("SELECT COUNT(*) FROM account_log WHERE account_uuid=? AND type=? AND created>?",
                    accountUuid.toString(), AccountLogEntryType.GENERATION, cutoff);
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
