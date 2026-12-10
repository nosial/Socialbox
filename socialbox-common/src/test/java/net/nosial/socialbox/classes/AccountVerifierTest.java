package net.nosial.socialbox.classes;

import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class AccountVerifierTest
{
    private static final PeerAddress ADDRESS = PeerAddress.parse("john@example.com");
    private static final long SKEW = 60_000L;

    @Test
    public void testPagedReplay()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        List<AccountLogEntry> log = log(account, 4);
        AccountState whole = AccountState.replay(ADDRESS, log);

        List<List<AccountLogEntry>> pages = new ArrayList<>();
        AccountState paged = AccountVerifier.replay(AccountState.empty(ADDRESS), (address, after) -> page(log, after, 2), Long.MAX_VALUE, pages::add);
        assertEquals(whole.getSeq(), paged.getSeq());
        assertArrayEquals(whole.getHash(), paged.getHash());
        assertEquals(2, pages.size());

        AccountState partial = AccountVerifier.replay(AccountState.empty(ADDRESS), (address, after) -> page(log, after, 2), 1, null);
        assertEquals(1, partial.getSeq());

        // A source that skips an entry, or serves another account's log, breaks the chain
        assertThrows(VerificationException.class, () -> AccountVerifier.replay(ADDRESS, (address, after) -> page(log, after + 1, 2)));
        List<AccountLogEntry> foreign = log(SigningKeyPair.generate(), 2);
        AccountState start = AccountState.replay(ADDRESS, log.subList(0, 1));
        assertThrows(VerificationException.class, () -> AccountVerifier.replay(start, (address, after) -> page(foreign, after, 2), Long.MAX_VALUE, null));
    }

    @Test
    public void testPinnedHead()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        List<AccountLogEntry> log = log(account, 3);
        AccountState pinned = AccountState.replay(ADDRESS, log.subList(0, 2));
        AccountState grown = AccountState.replay(ADDRESS, log);
        assertDoesNotThrow(() -> AccountVerifier.requireExtends(grown, pinned.getSeq(), pinned.getHash()));

        AccountState forked = AccountState.replay(ADDRESS, log.subList(0, 1));
        forked = forked.apply(add(forked, account));
        AccountState fork = forked;
        VerificationException e = assertThrows(VerificationException.class, () -> AccountVerifier.requireExtends(fork, pinned.getSeq(), pinned.getHash()));
        assertEquals(VerificationException.Reason.LOG_FORKED, e.getReason());
        assertThrows(VerificationException.class, () -> AccountVerifier.requireExtends(pinned, grown.getSeq(), grown.getHash()));
    }

    @Test
    public void testStanding()
    {
        SigningKeyPair host = SigningKeyPair.generate();
        TypedKey session = SigningKeyPair.generate().publicKey();
        AccountState state = AccountState.replay(ADDRESS, log(SigningKeyPair.generate(), 2));
        AccountLogHead head = new AccountLogHead(state.getSeq(), state.getHash());
        Standing standing = Standing.create(ADDRESS, session, StandingStatus.ACTIVE, head, 300_000L, host);

        assertDoesNotThrow(() -> AccountVerifier.verifyStanding(standing, ADDRESS, session, SKEW, host.publicKey()::equals));
        assertDoesNotThrow(() -> AccountVerifier.requireVouched(state, standing));

        assertStandingInvalid(() -> AccountVerifier.verifyStanding(null, ADDRESS, session, SKEW, key -> true));
        assertStandingInvalid(() -> AccountVerifier.verifyStanding(standing, PeerAddress.parse("jane@example.com"), session, SKEW, key -> true));
        assertStandingInvalid(() -> AccountVerifier.verifyStanding(standing, ADDRESS, SigningKeyPair.generate().publicKey(), SKEW, key -> true));
        assertStandingInvalid(() -> AccountVerifier.verifyStanding(standing, ADDRESS, session, SKEW, key -> false));

        Standing altered = new Standing(ADDRESS, session, StandingStatus.DISABLED, standing.logSeq(), standing.logHash(), standing.issued(), standing.expires(),
                standing.hostKey(), standing.signature());
        assertStandingInvalid(() -> AccountVerifier.verifyStanding(altered, ADDRESS, session, SKEW, key -> true));

        long now = System.currentTimeMillis();
        Standing expired = signed(host, session, head, now - 120_000L, now - 1);
        assertStandingInvalid(() -> AccountVerifier.verifyStanding(expired, ADDRESS, session, SKEW, key -> true));
        Standing future = signed(host, session, head, now + SKEW + 60_000L, now + SKEW + 120_000L);
        assertStandingInvalid(() -> AccountVerifier.verifyStanding(future, ADDRESS, session, SKEW, key -> true));

        AccountState older = AccountState.replay(ADDRESS, List.of());
        assertStandingInvalid(() -> AccountVerifier.requireVouched(older, standing));
    }

    /**
     * Creates an active standing statement for the test account and signs it with the host key pair.
     *
     * @param host The host signing key pair used to set the host public key and produce the signature.
     * @param session The session key associated with the standing.
     * @param head The account log head whose sequence and hash are vouched for.
     * @param issued The issue time of the standing in milliseconds.
     * @param expires The expiration time of the standing in milliseconds.
     * @return The signed standing statement.
     */
    private static Standing signed(SigningKeyPair host, TypedKey session, AccountLogHead head, long issued, long expires)
    {
        Standing unsigned = new Standing(ADDRESS, session, StandingStatus.ACTIVE, head.seq(), head.hash(), issued, expires, host.publicKey(), new byte[0]);
        return new Standing(ADDRESS, session, StandingStatus.ACTIVE, head.seq(), head.hash(), issued, expires, host.publicKey(), host.sign(unsigned.tbs()));
    }

    /**
     * Asserts that running the action fails with a verification exception whose reason is an invalid standing.
     *
     * @param action The action expected to throw a standing-invalid verification exception.
     */
    private static void assertStandingInvalid(Runnable action)
    {
        VerificationException e = assertThrows(VerificationException.class, action::run);
        assertEquals(VerificationException.Reason.STANDING_INVALID, e.getReason());
    }

    /**
     * Creates an account log containing a genesis entry followed by additional signed entries until the requested
     * number of entries is reached.
     *
     * @param account the account signing key pair used to create and sign log entries
     * @param entries the total number of log entries to include
     * @return the generated account log entries
     */
    private static List<AccountLogEntry> log(SigningKeyPair account, int entries)
    {
        List<AccountLogEntry> log = new ArrayList<>();
        log.add(AccountLogEntry.genesis(ADDRESS, account, SyncCryptography.accountKexKeyPair(ADDRESS, account).publicKey()));
        AccountState state = AccountState.replay(ADDRESS, log);
        while(log.size() < entries)
        {
            AccountLogEntry next = add(state, account);
            log.add(next);
            state = state.apply(next);
        }

        return log;
    }

    /**
     * Creates a session-add account log entry for the supplied account state.
     *
     * @param state the account state used to create the log entry
     * @param account the account signing key pair used to authorize the log entry
     * @return the created session-add account log entry
     */
    private static AccountLogEntry add(AccountState state, SigningKeyPair account)
    {
        return AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_ADD, SigningKeyPair.generate().publicKey(),
                KeyExchangeKeyPair.generate().publicKey(), null, account);
    }

    /**
     * Returns a page of account log entries with sequence numbers greater than the supplied sequence.
     *
     * @param log the account log entries to page
     * @param after the sequence number after which entries should be included
     * @param size the maximum number of entries to return
     * @return the filtered page of account log entries
     */
    private static List<AccountLogEntry> page(List<AccountLogEntry> log, long after, int size)
    {
        return log.stream().filter(entry -> entry.seq() > after).limit(size).toList();
    }
}
