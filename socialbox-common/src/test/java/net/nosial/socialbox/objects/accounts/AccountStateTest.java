package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.classes.TestLogs;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import net.nosial.socialbox.classes.AccountVerifier;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import org.junit.jupiter.api.Test;

import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AccountStateTest
{
    private static final PeerAddress ADDRESS = PeerAddress.parse("john@example.com");

    @Test
    public void testSessionLifecycle()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountState state = genesis(account);
        assertEquals(account.publicKey(), state.getAccountKey());
        assertEquals(SyncCryptography.accountKexKeyPair(ADDRESS, account).publicKey(), state.getAccountKexKey());
        assertEquals(1, state.getSeq());

        TypedKey session = SigningKeyPair.generate().publicKey();
        state = state.apply(add(state, account, session));
        assertEquals(SessionStatus.ACTIVE, state.getSessionStatus(session));
        assertEquals(1, state.countActiveSessions());

        AccountState beforeRevoke = state;
        state = state.apply(entry(state, account, AccountLogEntryType.SESSION_REVOKE, session));
        assertEquals(SessionStatus.REVOKED, state.getSessionStatus(session));
        assertTrue(state.extendsHead(beforeRevoke.getSeq(), beforeRevoke.getHash()));
        assertFalse(beforeRevoke.extendsHead(state.getSeq(), state.getHash()));

        // Revocation is final
        AccountState revoked = state;
        assertInvalid(() -> revoked.apply(entry(revoked, account, AccountLogEntryType.SESSION_REVOKE, session)));
    }

    @Test
    public void testSessionsCannotFillTheLog()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        SigningKeyPair session = SigningKeyPair.generate();
        List<TypedKey> recovery = List.of(SigningKeyPair.generate().publicKey(), SigningKeyPair.generate().publicKey());
        AccountState state = genesis(account);
        state = state.apply(add(state, account, session.publicKey()));
        long open = ProtocolConstant.ACCOUNT_LOG_MAX_ENTRIES.getValue() - ProtocolConstant.ACCOUNT_LOG_RESERVED.getValue();
        while(state.getSeq() < open - 2)
        {
            state = state.apply(entry(state, account, AccountLogEntryType.RECOVERY_KEY_SET, recovery.get((int) (state.getSeq() % 2))));
        }

        AccountState full = state.apply(generation(state, session, List.of(session.publicKey())));
        assertEquals(open - 1, full.getSeq());
        assertInvalid(() -> full.apply(generation(full, session, List.of(session.publicKey()))));
        AccountState revoked = full.apply(entry(full, account, AccountLogEntryType.SESSION_REVOKE, session.publicKey()));
        assertEquals(SessionStatus.REVOKED, revoked.getSessionStatus(session.publicKey()));
    }

    @Test
    public void testGenesisTimeIsTheAccountsBirth()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountLogEntry genesis = AccountLogEntry.genesis(ADDRESS, account, SyncCryptography.accountKexKeyPair(ADDRESS, account).publicKey());
        AccountState state = AccountState.replay(ADDRESS, List.of(genesis));
        state = state.apply(entry(state, account, AccountLogEntryType.RECOVERY_KEY_SET, SigningKeyPair.generate().publicKey()));
        AccountState later = state.apply(add(state, account, SigningKeyPair.generate().publicKey()));
        assertEquals(genesis.time(), state.getGenesisTime());
        assertEquals(genesis.time(), later.getGenesisTime());
        assertEquals(0, AccountState.empty(ADDRESS).getGenesisTime());
    }

    @Test
    public void testOnlyTheAccountKeyWrites()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountState state = genesis(account);
        SigningKeyPair server = SigningKeyPair.generate();
        assertInvalid(() -> state.apply(add(state, server, SigningKeyPair.generate().publicKey())));
    }

    @Test
    public void testTamperingIsDetected()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountState state = genesis(account);
        AccountLogEntry entry = add(state, account, SigningKeyPair.generate().publicKey());

        AccountLogEntry changed = new AccountLogEntry(entry.address(), entry.seq(), entry.prev(), entry.type(), entry.key(),
                KeyExchangeKeyPair.generate().publicKey(), entry.members(), null, null, 0, null, false, null, entry.time(), entry.signer(), entry.signature());
        assertInvalid(() -> state.apply(changed));

        AccountState next = state.apply(entry);
        assertInvalid(() -> next.apply(entry));

        AccountLogEntry otherAccount = AccountLogEntry.genesis(PeerAddress.parse("jane@example.com"), account,
                KeyExchangeKeyPair.generate().publicKey());
        assertInvalid(() -> AccountVerifier.requireHeld(AccountState.replay(ADDRESS, List.of(otherAccount)), ADDRESS));
    }

    @Test
    public void testAccountKeyRotation()
    {
        SigningKeyPair oldKey = SigningKeyPair.generate();
        SigningKeyPair newKey = SigningKeyPair.generate();
        AccountState state = genesis(oldKey);
        state = state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.ACCOUNT_KEY_ROTATE, newKey.publicKey(),
                SyncCryptography.accountKexKeyPair(ADDRESS, newKey).publicKey(), null, oldKey));
        assertEquals(newKey.publicKey(), state.getAccountKey());
        assertEquals(SyncCryptography.accountKexKeyPair(ADDRESS, newKey).publicKey(), state.getAccountKexKey());

        AccountState rotated = state;
        assertInvalid(() -> rotated.apply(add(rotated, oldKey, SigningKeyPair.generate().publicKey())));
        assertEquals(1, rotated.apply(add(rotated, newKey, SigningKeyPair.generate().publicKey())).countActiveSessions());
    }

    @Test
    public void testGenerations()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        SigningKeyPair laptop = SigningKeyPair.generate();
        SigningKeyPair phone = SigningKeyPair.generate();
        AccountState state = genesis(account);
        state = state.apply(add(state, account, laptop.publicKey()));
        state = state.apply(add(state, account, phone.publicKey()));

        state = state.apply(generation(state, account, List.of(laptop.publicKey(), phone.publicKey())));
        assertEquals(1, state.getCurrentGeneration().number());
        assertTrue(state.getCurrentGeneration().includes(phone.publicKey()));

        // An active session rotates without the account key, excluding the phone
        state = state.apply(generation(state, laptop, List.of(laptop.publicKey())));
        assertEquals(2, state.getCurrentGeneration().number());
        assertFalse(state.getCurrentGeneration().includes(phone.publicKey()));
        assertEquals(laptop.publicKey(), state.getCurrentGeneration().signer());

        AccountState current = state;
        assertInvalid(() -> current.apply(generation(current, SigningKeyPair.generate(), List.of(laptop.publicKey()))));
        AccountState revokedPhone = state.apply(entry(state, account, AccountLogEntryType.SESSION_REVOKE, phone.publicKey()));
        assertInvalid(() -> revokedPhone.apply(generation(revokedPhone, phone, List.of(laptop.publicKey()))));
        assertInvalid(() -> revokedPhone.apply(generation(revokedPhone, laptop, List.of(laptop.publicKey(), phone.publicKey()))));
        assertInvalid(() -> revokedPhone.apply(generation(revokedPhone, laptop, List.of(SigningKeyPair.generate().publicKey()))));

        assertInvalid(() -> revokedPhone.apply(add(revokedPhone, laptop, SigningKeyPair.generate().publicKey())));
    }

    @Test
    public void testGenerationsNameTheirRootSecret()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountState state = genesis(account);
        TypedKey session = SigningKeyPair.generate().publicKey();
        AccountState added = state.apply(add(state, account, session));
        assertInvalid(() -> added.apply(AccountLogEntry.create(added, ADDRESS, AccountLogEntryType.GENERATION, KeyExchangeKeyPair.generate().publicKey(), null,
                List.of(session), account)));
        AccountState started = added.apply(generation(added, account, List.of(session)));
        assertEquals(32, started.getCurrentGeneration().rootCheck().length);
        assertEquals(Long.MAX_VALUE, started.getReplaced(1));
        assertEquals(0, started.getReplaced(2));
        AccountState next = started.apply(generation(started, account, List.of(session)));
        assertEquals(next.getCurrentGeneration().time(), next.getReplaced(1));
    }

    @Test
    public void testFutureEntryIsRefused()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountState state = genesis(account);
        AccountLogEntry entry = add(state, account, SigningKeyPair.generate().publicKey());
        long future = System.currentTimeMillis() + 86_400_000L;
        AccountLogEntry unsigned = new AccountLogEntry(entry.address(), entry.seq(), entry.prev(), entry.type(), entry.key(), entry.kexKey(),
                entry.members(), null, null, 0, null, false, null, future, entry.signer(), new byte[0]);
        AccountLogEntry dated = new AccountLogEntry(entry.address(), entry.seq(), entry.prev(), entry.type(), entry.key(), entry.kexKey(),
                entry.members(), null, null, 0, null, false, null, future, entry.signer(), account.sign(unsigned.tbs()));
        assertInvalid(() -> state.apply(dated));
    }

    @Test
    public void testMoveKeepsIdentityAndOrigin()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountState state = genesis(account);
        byte[] id = state.getAccountId();
        PeerAddress moved = PeerAddress.parse("john@teapot.com");

        AccountState before = state;
        assertInvalid(() -> before.apply(AccountLogEntry.move(before, PeerAddress.parse("johnny@example.com"), account)));
        assertInvalid(() -> before.apply(AccountLogEntry.move(before, moved, SigningKeyPair.generate())));

        state = state.apply(AccountLogEntry.move(state, moved, account));
        assertEquals(moved, state.getAddress());
        assertEquals(ADDRESS, state.getOrigin());
        assertTrue(state.isKnownAddress(ADDRESS));
        assertEquals(ADDRESS, state.getAddressAt(1));
        assertEquals(moved, state.getAddressAt(2));
        assertArrayEquals(id, state.getAccountId());

        AccountState after = state;
        assertInvalid(() -> after.apply(add(after, account, SigningKeyPair.generate().publicKey())));
        state = state.apply(AccountLogEntry.create(state, moved, AccountLogEntryType.SESSION_ADD, SigningKeyPair.generate().publicKey(),
                KeyExchangeKeyPair.generate().publicKey(), null, account));
        assertEquals(3, state.getSeq());
    }

    @Test
    public void testAccountIdVector()
    {
        byte[] genesisHash = new byte[32];
        for(int i = 0; i < 32; i++)
        {
            genesisHash[i] = (byte) i;
        }

        assertEquals("60d5b9bcd76ccdfebb382abb87c8061e8499bbeb1801c36ae5d548fc68cc820d", HexFormat.of().formatHex(AccountState.accountId(genesisHash)));
    }

    @Test
    public void testRecoveryKeyOverridesWithinWindow()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        SigningKeyPair recovery = SigningKeyPair.generate();
        AccountState state = genesis(account);
        state = state.apply(entry(state, account, AccountLogEntryType.RECOVERY_KEY_SET, recovery.publicKey()));
        AccountState fork = state;

        AccountState stolen = fork.apply(AccountLogEntry.move(fork, PeerAddress.parse("john@evil.com"), account));

        assertInvalid(() -> fork.apply(add(fork, recovery, SigningKeyPair.generate().publicKey())));

        SigningKeyPair newAccount = SigningKeyPair.generate();
        AccountState recovered = fork.apply(AccountLogEntry.create(fork, ADDRESS, AccountLogEntryType.ACCOUNT_KEY_ROTATE, newAccount.publicKey(),
                SyncCryptography.accountKexKeyPair(ADDRESS, newAccount).publicKey(), null, recovery));
        assertEquals(newAccount.publicKey(), recovered.getAccountKey());
        assertEquals(AccountVerifier.Fork.RECOVERED, AccountVerifier.resolve(stolen, recovered));

        assertEquals(AccountVerifier.Fork.EQUIVOCATION, AccountVerifier.resolve(recovered, stolen));
        AccountState other = fork.apply(add(fork, account, SigningKeyPair.generate().publicKey()));
        assertEquals(AccountVerifier.Fork.EQUIVOCATION, AccountVerifier.resolve(stolen, other));
        assertEquals(AccountVerifier.Fork.EXTENDS, AccountVerifier.resolve(fork, stolen));
    }

    @Test
    public void testBackdatingGivesAThiefNothing()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        SigningKeyPair recovery = SigningKeyPair.generate();
        long start = System.currentTimeMillis() - 3 * ProtocolConstant.OVERRIDE_WINDOW.getValue();
        AccountLogEntry genesis = dated(AccountLogEntry.genesis(ADDRESS, account, SyncCryptography.accountKexKeyPair(ADDRESS, account).publicKey()), start, account);
        AccountState state = AccountState.replay(ADDRESS, List.of(genesis));
        AccountState fork = state.apply(dated(entry(state, account, AccountLogEntryType.RECOVERY_KEY_SET, recovery.publicKey()), start, account));

        SigningKeyPair thief = SigningKeyPair.generate();
        AccountState replaced = fork.apply(dated(entry(fork, account, AccountLogEntryType.RECOVERY_KEY_SET, thief.publicKey()), start, account));
        AccountState stolen = replaced.apply(AccountLogEntry.move(replaced, PeerAddress.parse("john@evil.com"), account));

        SigningKeyPair next = SigningKeyPair.generate();
        AccountState recovered = fork.apply(AccountLogEntry.create(fork, ADDRESS, AccountLogEntryType.ACCOUNT_KEY_ROTATE, next.publicKey(),
                SyncCryptography.accountKexKeyPair(ADDRESS, next).publicKey(), null, recovery));
        assertEquals(AccountVerifier.Fork.RECOVERED, AccountVerifier.resolve(stolen, recovered));

        AccountState handed = fork.apply(entry(fork, recovery, AccountLogEntryType.RECOVERY_KEY_SET, thief.publicKey()));
        assertEquals(AccountVerifier.Fork.EQUIVOCATION, AccountVerifier.resolve(handed, stolen));
        assertEquals(AccountVerifier.Fork.EQUIVOCATION, AccountVerifier.resolve(handed, recovered));
    }

    @Test
    public void testOnlyCompromisedRevocationsNameSpaceHeads()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        TypedKey phone = SigningKeyPair.generate().publicKey();
        AccountState genesis = genesis(account);
        AccountState state = genesis.apply(add(genesis, account, phone));
        List<byte[]> heads = List.of(Cryptography.hash("head".getBytes(StandardCharsets.UTF_8)));
        AccountLogEntry revoked = AccountLogEntry.revokeCompromised(state, ADDRESS, phone, null, null, heads, account);
        assertArrayEquals(heads.getFirst(), state.apply(revoked).getSession(phone).spaceHeads().getFirst());

        for(List<byte[]> bad : List.of(List.of(new byte[31]), Collections.nCopies(AccountLogEntry.MAX_SPACE_HEADS + 1, heads.getFirst())))
        {
            assertFalse(AccountLogEntry.revokeCompromised(state, ADDRESS, phone, null, null, bad, account).isWellFormed());
        }

        AccountLogEntry retired = new AccountLogEntry(revoked.address(), revoked.seq(), revoked.prev(), revoked.type(), revoked.key(), null, null, null, null, 0,
                null, false, heads, revoked.time(), revoked.signer(), revoked.signature());
        assertFalse(retired.isWellFormed());
    }

    @Test
    public void testReplayStopsAtProvedHead()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        List<AccountLogEntry> log = new ArrayList<>(TestLogs.start(ADDRESS, account, SigningKeyPair.generate()));
        AccountState state = AccountState.replay(ADDRESS, log);
        AccountLogEntry first = add(state, account, SigningKeyPair.generate().publicKey());
        state = state.apply(first);
        AccountLogEntry second = add(state, account, SigningKeyPair.generate().publicKey());
        log.addAll(List.of(first, second));
        AccountVerifier.LogSource source = (address, after) -> log.stream().filter(entry -> entry.seq() > after).toList();

        assertEquals(3, AccountVerifier.replay(AccountState.empty(ADDRESS), source, Long.MAX_VALUE, null).getSeq());
        assertEquals(3, AccountVerifier.replay(AccountState.empty(ADDRESS), source, 3, null).getSeq());
        assertInvalid(() -> AccountVerifier.replay(AccountState.empty(ADDRESS), source, 2, null));
    }

    @Test
    public void testEveryAccountStartsWithARecoveryKey()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        SigningKeyPair recovery = SigningKeyPair.generate();
        AccountState empty = AccountState.replay(ADDRESS, TestLogs.start(ADDRESS, account, recovery).subList(0, 1));
        assertInvalid(() -> empty.apply(add(empty, account, SigningKeyPair.generate().publicKey())));
        assertInvalid(() -> empty.apply(AccountLogEntry.move(empty, PeerAddress.parse("john@teapot.com"), account)));
        assertInvalid(() -> empty.apply(entry(empty, account, AccountLogEntryType.RECOVERY_KEY_SET, null)));
        assertInvalid(() -> empty.apply(entry(empty, account, AccountLogEntryType.RECOVERY_KEY_SET, account.publicKey())));
        assertInvalid(() -> empty.apply(entry(empty, recovery, AccountLogEntryType.RECOVERY_KEY_SET, recovery.publicKey())));

        AccountState state = empty.apply(entry(empty, account, AccountLogEntryType.RECOVERY_KEY_SET, recovery.publicKey()));
        assertEquals(recovery.publicKey(), state.getRecoveryKey());
        assertInvalid(() -> state.apply(entry(state, account, AccountLogEntryType.RECOVERY_KEY_SET, null)));
        assertInvalid(() -> state.apply(add(state, account, recovery.publicKey())));

        PeerAddress bot = PeerAddress.parse("newsbot@example.com");
        assertTrue(bot.isBot());
        AccountState created = AccountState.replay(bot, TestLogs.start(bot, account, recovery).subList(0, 1));
        assertEquals(1, created.apply(AccountLogEntry.create(created, bot, AccountLogEntryType.SESSION_ADD, SigningKeyPair.generate().publicKey(),
                KeyExchangeKeyPair.generate().publicKey(), null, account)).getSeq());
    }

    @Test
    public void testRevokedSessionsVouch()
    {
        TypedKey key = SigningKeyPair.generate().publicKey();
        TypedKey kex = KeyExchangeKeyPair.generate().publicKey();
        long skew = ProtocolConstant.MAX_CLOCK_SKEW.getValue();
        AccountSession active = new AccountSession(key, kex, 1_000, 0, SessionStatus.ACTIVE, null, null, false, null);
        AccountSession retired = new AccountSession(key, kex, 1_000, 5_000, SessionStatus.REVOKED, null, null, false, null);
        AccountSession compromised = new AccountSession(key, kex, 1_000, 5_000, SessionStatus.REVOKED, null, null, true, null);

        assertTrue(active.vouchesFor(9_000, 9_000));
        assertFalse(active.vouchesFor(1_000 - skew - 1, 9_000), "signed before the session was added");

        assertTrue(retired.vouchesFor(5_000, 9_000));
        assertFalse(retired.vouchesFor(5_001, 9_000));

        assertFalse(compromised.vouchesFor(4_000, 6_000), "backdated by a thief");
        assertTrue(compromised.vouchesFor(4_000, 4_500));
    }

    /**
     * Signs an entry again with another time.
     */
    private static AccountLogEntry dated(AccountLogEntry entry, long time, SigningKeyPair signer)
    {
        AccountLogEntry unsigned = new AccountLogEntry(entry.address(), entry.seq(), entry.prev(), entry.type(), entry.key(), entry.kexKey(),
                entry.members(), entry.blocksHead(), entry.revocationsHead(), entry.chainFrom(), entry.rootCheck(), entry.compromised(), entry.spaceHeads(), time, entry.signer(), new byte[0]);
        return new AccountLogEntry(entry.address(), entry.seq(), entry.prev(), entry.type(), entry.key(), entry.kexKey(), entry.members(),
                entry.blocksHead(), entry.revocationsHead(), entry.chainFrom(), entry.rootCheck(), entry.compromised(), entry.spaceHeads(), time, entry.signer(), signer.sign(unsigned.tbs()));
    }

    /**
     * Creates the state of a new account at the test address, with its recovery key.
     *
     * @param account the signing key pair used to create the genesis account log entry
     * @return the account state
     */
    private static AccountState genesis(SigningKeyPair account)
    {
        return TestLogs.registered(ADDRESS, account);
    }

    /**
     * Creates an account log entry that adds the supplied session key to the test account state.
     *
     * @param state the current account state used to derive the new log entry
     * @param signer the signing key pair used to sign the session-add entry
     * @param session the session key to add to the account
     * @return the account log entry representing the session key addition
     */
    private static AccountLogEntry add(AccountState state, SigningKeyPair signer, TypedKey session)
    {
        return AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_ADD, session, KeyExchangeKeyPair.generate().publicKey(), null, signer);
    }

    /**
     * Creates an account log entry for the next generation of the test account state.
     *
     * @param state the current account state used to determine the next generation number
     * @param signer the signing key pair used to sign the generation entry
     * @param members the member keys to include in the generated account log entry
     * @return the account log entry representing creation of the next account generation
     */
    private static AccountLogEntry generation(AccountState state, SigningKeyPair signer, List<TypedKey> members)
    {
        return SyncCryptography.generationEntry(state, ADDRESS, ADDRESS, SyncCryptography.Secrets.generate(), members, 0, signer);
    }

    /**
     * Creates an account log entry for the test account address with the supplied type and key.
     *
     * @param state the current account state used to derive the new log entry
     * @param signer the signing key pair used to sign the account log entry
     * @param type the type of account log entry to create
     * @param key the key associated with the account log entry
     * @return the created account log entry
     */
    private static AccountLogEntry entry(AccountState state, SigningKeyPair signer, AccountLogEntryType type, TypedKey key)
    {
        return AccountLogEntry.create(state, ADDRESS, type, key, null, null, signer);
    }

    /**
     * Asserts that running the supplied action fails with a verification exception caused by an
     * invalid account log.
     *
     * @param action the action expected to throw a verification exception with reason LOG_INVALID
     */
    private static void assertInvalid(Runnable action)
    {
        var e = assertThrows(VerificationException.class, action::run);
        assertEquals(VerificationException.Reason.LOG_INVALID, e.getReason());
    }
}
