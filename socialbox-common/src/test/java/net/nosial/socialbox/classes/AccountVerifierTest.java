package net.nosial.socialbox.classes;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountPins;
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
        List<AccountLogEntry> log = log(account, 4);
        AccountState pinned = AccountState.replay(ADDRESS, log.subList(0, 3));
        AccountState grown = AccountState.replay(ADDRESS, log);
        long now = System.currentTimeMillis();
        AccountPins pins = AccountPins.of(pinned, now);
        assertDoesNotThrow(() -> AccountVerifier.requireExtends(grown, pins, now, List::of, head -> false));

        AccountState forked = AccountState.replay(ADDRESS, log.subList(0, 2));
        forked = forked.apply(add(forked, account));
        AccountState fork = forked;
        VerificationException e = assertThrows(VerificationException.class, () -> AccountVerifier.requireExtends(fork, pins, now, List::of, head -> false));
        assertEquals(VerificationException.Reason.LOG_FORKED, e.getReason());
        assertThrows(VerificationException.class, () -> AccountVerifier.requireExtends(pinned, AccountPins.of(grown, now), now, List::of, head -> false));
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

    private static Standing signed(SigningKeyPair host, TypedKey session, AccountLogHead head, long issued, long expires)
    {
        Standing unsigned = new Standing(ADDRESS, session, StandingStatus.ACTIVE, head.seq(), head.hash(), issued, expires, host.publicKey(), new byte[0]);
        return new Standing(ADDRESS, session, StandingStatus.ACTIVE, head.seq(), head.hash(), issued, expires, host.publicKey(), host.sign(unsigned.tbs()));
    }

    private static void assertStandingInvalid(Runnable action)
    {
        VerificationException e = assertThrows(VerificationException.class, action::run);
        assertEquals(VerificationException.Reason.STANDING_INVALID, e.getReason());
    }

    private static List<AccountLogEntry> log(SigningKeyPair account, int entries)
    {
        List<AccountLogEntry> log = new ArrayList<>();
        log.addAll(TestLogs.start(ADDRESS, account, SigningKeyPair.generate()));
        AccountState state = AccountState.replay(ADDRESS, log);
        while(log.size() < entries)
        {
            AccountLogEntry next = add(state, account);
            log.add(next);
            state = state.apply(next);
        }

        return log;
    }

    private static AccountLogEntry add(AccountState state, SigningKeyPair account)
    {
        return AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_ADD, SigningKeyPair.generate().publicKey(),
                KeyExchangeKeyPair.generate().publicKey(), null, account);
    }

    private static List<AccountLogEntry> page(List<AccountLogEntry> log, long after, int size)
    {
        return log.stream().filter(entry -> entry.seq() > after).limit(size).toList();
    }

    @Test
    public void testSessionsOfGoneAccounts()
    {
        SigningKeyPair host = SigningKeyPair.generate();
        TypedKey session = SigningKeyPair.generate().publicKey();
        AccountLogHead head = new AccountLogHead(1, new byte[32]);
        long now = System.currentTimeMillis();
        long day = 86_400_000L;
        Standing first = signed(host, session, head, now - 10 * day, now - 10 * day + 60_000L);
        Standing newest = signed(host, session, head, now - 5 * day, now - 5 * day + 60_000L);
        List<Standing> both = List.of(newest, first);

        assertTrue(AccountVerifier.wasSession(both, ADDRESS, session, now - 7 * day, standing -> host.publicKey().equals(standing.hostKey())), "active before and after is active in between");
        assertTrue(AccountVerifier.wasSession(List.of(first), ADDRESS, session, now - 10 * day - 5_000L, standing -> host.publicKey().equals(standing.hostKey())), "signed just before it was asked for");
        assertFalse(AccountVerifier.wasSession(List.of(first), ADDRESS, session, now - 7 * day, standing -> host.publicKey().equals(standing.hostKey())));
        assertFalse(AccountVerifier.wasSession(both, ADDRESS, session, now - 12 * day, standing -> host.publicKey().equals(standing.hostKey())));
        assertFalse(AccountVerifier.wasSession(both, ADDRESS, session, now, standing -> host.publicKey().equals(standing.hostKey())));
        assertFalse(AccountVerifier.wasSession(both, ADDRESS, SigningKeyPair.generate().publicKey(), now - 7 * day, standing -> host.publicKey().equals(standing.hostKey())));
        assertFalse(AccountVerifier.wasSession(both, PeerAddress.parse("jane@example.com"), session, now - 7 * day, standing -> host.publicKey().equals(standing.hostKey())));
        assertFalse(AccountVerifier.wasSession(both, ADDRESS, session, now - 7 * day, key -> false), "a host key the reader does not trust");
        assertFalse(AccountVerifier.wasSession(List.of(), ADDRESS, session, now, key -> true));

        Standing moved = new Standing(ADDRESS, session, StandingStatus.ACTIVE, first.logSeq(), first.logHash(), now, now + 60_000L, first.hostKey(), first.signature());
        assertFalse(AccountVerifier.wasSession(List.of(first, moved), ADDRESS, session, now - 7 * day, key -> true));
    }
}
