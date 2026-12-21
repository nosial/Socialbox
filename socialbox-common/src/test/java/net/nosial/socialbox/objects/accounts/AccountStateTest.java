package net.nosial.socialbox.objects.accounts;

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
        assertEquals(0, state.getSeq());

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
    public void testGenesisTimeIsTheAccountsBirth()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountLogEntry genesis = AccountLogEntry.genesis(ADDRESS, account, SyncCryptography.accountKexKeyPair(ADDRESS, account).publicKey());
        AccountState state = AccountState.replay(ADDRESS, List.of(genesis));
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
                KeyExchangeKeyPair.generate().publicKey(), entry.members(), null, null, 0, false, entry.time(), entry.signer(), entry.signature());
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

        // Strangers and revoked sessions cannot rotate; generations only include active sessions
        AccountState current = state;
        assertInvalid(() -> current.apply(generation(current, SigningKeyPair.generate(), List.of(laptop.publicKey()))));
        AccountState revokedPhone = state.apply(entry(state, account, AccountLogEntryType.SESSION_REVOKE, phone.publicKey()));
        assertInvalid(() -> revokedPhone.apply(generation(revokedPhone, phone, List.of(laptop.publicKey()))));
        assertInvalid(() -> revokedPhone.apply(generation(revokedPhone, laptop, List.of(laptop.publicKey(), phone.publicKey()))));
        assertInvalid(() -> revokedPhone.apply(generation(revokedPhone, laptop, List.of(SigningKeyPair.generate().publicKey()))));

        // Sessions may only sign generations, never session changes
        assertInvalid(() -> revokedPhone.apply(add(revokedPhone, laptop, SigningKeyPair.generate().publicKey())));
    }

    @Test
    public void testFutureEntryIsRefused()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountState state = genesis(account);
        AccountLogEntry entry = add(state, account, SigningKeyPair.generate().publicKey());
        long future = System.currentTimeMillis() + 86_400_000L;
        AccountLogEntry unsigned = new AccountLogEntry(entry.address(), entry.seq(), entry.prev(), entry.type(), entry.key(), entry.kexKey(),
                entry.members(), null, null, 0, false, future, entry.signer(), new byte[0]);
        AccountLogEntry dated = new AccountLogEntry(entry.address(), entry.seq(), entry.prev(), entry.type(), entry.key(), entry.kexKey(),
                entry.members(), null, null, 0, false, future, entry.signer(), account.sign(unsigned.tbs()));
        assertInvalid(() -> state.apply(dated));
    }

    @Test
    public void testMoveKeepsIdentityAndOrigin()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountState state = genesis(account);
        byte[] id = state.getAccountId();
        PeerAddress moved = PeerAddress.parse("john@teapot.com");

        // A move must leave the domain, and only account or recovery keys sign one
        AccountState before = state;
        assertInvalid(() -> before.apply(AccountLogEntry.move(before, PeerAddress.parse("johnny@example.com"), account)));
        assertInvalid(() -> before.apply(AccountLogEntry.move(before, moved, SigningKeyPair.generate())));

        state = state.apply(AccountLogEntry.move(state, moved, account));
        assertEquals(moved, state.getAddress());
        assertEquals(ADDRESS, state.getOrigin());
        assertTrue(state.isKnownAddress(ADDRESS));
        assertEquals(ADDRESS, state.getAddressAt(0));
        assertEquals(moved, state.getAddressAt(1));
        assertArrayEquals(id, state.getAccountId());

        // Later entries carry the new address; the old one is refused
        AccountState after = state;
        assertInvalid(() -> after.apply(add(after, account, SigningKeyPair.generate().publicKey())));
        state = state.apply(AccountLogEntry.create(state, moved, AccountLogEntryType.SESSION_ADD, SigningKeyPair.generate().publicKey(),
                KeyExchangeKeyPair.generate().publicKey(), null, account));
        assertEquals(2, state.getSeq());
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

        // A thief with the identity file moves the account away
        AccountState stolen = fork.apply(AccountLogEntry.move(fork, PeerAddress.parse("john@evil.com"), account));

        // The recovery key signs only its own entry types
        assertInvalid(() -> fork.apply(add(fork, recovery, SigningKeyPair.generate().publicKey())));

        SigningKeyPair newAccount = SigningKeyPair.generate();
        // Dated a second later, since an override must come after the entry it replaces
        AccountState recovered = fork.apply(dated(AccountLogEntry.create(fork, ADDRESS, AccountLogEntryType.ACCOUNT_KEY_ROTATE, newAccount.publicKey(),
                SyncCryptography.accountKexKeyPair(ADDRESS, newAccount).publicKey(), null, recovery), System.currentTimeMillis() + 1_000, recovery));
        assertEquals(newAccount.publicKey(), recovered.getAccountKey());
        assertEquals(AccountVerifier.Fork.RECOVERED, AccountVerifier.resolve(stolen, recovered));
        assertTrue(AccountVerifier.overridesPin(recovered, stolen.getSeq(), 0));
        // A device that pinned the head long after the recovery entry claims to be signed takes no such branch
        assertTrue(AccountVerifier.overridesPin(recovered, stolen.getSeq(), System.currentTimeMillis()));
        assertFalse(AccountVerifier.overridesPin(recovered, stolen.getSeq(), System.currentTimeMillis() + 2 * ProtocolConstant.OVERRIDE_WINDOW.getValue()));

        // The thief's branch never overrides the owner's, and two account-signed branches are equivocation
        assertEquals(AccountVerifier.Fork.EQUIVOCATION, AccountVerifier.resolve(recovered, stolen));
        AccountState other = fork.apply(add(fork, account, SigningKeyPair.generate().publicKey()));
        assertEquals(AccountVerifier.Fork.EQUIVOCATION, AccountVerifier.resolve(stolen, other));
        assertEquals(AccountVerifier.Fork.EXTENDS, AccountVerifier.resolve(fork, stolen));
    }

    @Test
    public void testOverrideWindowCloses()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        SigningKeyPair recovery = SigningKeyPair.generate();
        long start = System.currentTimeMillis() - ProtocolConstant.OVERRIDE_WINDOW.getValue() - 60_000;
        AccountLogEntry genesis = dated(AccountLogEntry.genesis(ADDRESS, account, SyncCryptography.accountKexKeyPair(ADDRESS, account).publicKey()), start, account);
        AccountState state = AccountState.replay(ADDRESS, List.of(genesis));
        state = state.apply(dated(entry(state, account, AccountLogEntryType.RECOVERY_KEY_SET, recovery.publicKey()), start, account));
        AccountState fork = state;
        AccountState old = fork.apply(dated(add(fork, account, SigningKeyPair.generate().publicKey()), start, account));
        AccountState late = fork.apply(entry(fork, recovery, AccountLogEntryType.RECOVERY_KEY_SET, SigningKeyPair.generate().publicKey()));
        assertEquals(AccountVerifier.Fork.EQUIVOCATION, AccountVerifier.resolve(old, late));
    }

    @Test
    public void testReplayStopsAtProvedHead()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        AccountLogEntry genesis = AccountLogEntry.genesis(ADDRESS, account, SyncCryptography.accountKexKeyPair(ADDRESS, account).publicKey());
        AccountState state = AccountState.replay(ADDRESS, List.of(genesis));
        AccountLogEntry first = add(state, account, SigningKeyPair.generate().publicKey());
        state = state.apply(first);
        AccountLogEntry second = add(state, account, SigningKeyPair.generate().publicKey());
        List<AccountLogEntry> log = List.of(genesis, first, second);
        AccountVerifier.LogSource source = (address, after) -> log.stream().filter(entry -> entry.seq() > after).toList();

        assertEquals(2, AccountVerifier.replay(AccountState.empty(ADDRESS), source, Long.MAX_VALUE, null).getSeq());
        assertEquals(2, AccountVerifier.replay(AccountState.empty(ADDRESS), source, 2, null).getSeq());
        // A source that serves past the head the verifier proved is refused rather than replayed
        assertInvalid(() -> AccountVerifier.replay(AccountState.empty(ADDRESS), source, 1, null));
    }

    @Test
    public void testRevokedSessionsVouch()
    {
        TypedKey key = SigningKeyPair.generate().publicKey();
        TypedKey kex = KeyExchangeKeyPair.generate().publicKey();
        long skew = ProtocolConstant.MAX_CLOCK_SKEW.getValue();
        AccountSession active = new AccountSession(key, kex, 1_000, 0, SessionStatus.ACTIVE, null, null, false);
        AccountSession retired = new AccountSession(key, kex, 1_000, 5_000, SessionStatus.REVOKED, null, null, false);
        AccountSession compromised = new AccountSession(key, kex, 1_000, 5_000, SessionStatus.REVOKED, null, null, true);

        assertTrue(active.vouchesFor(9_000, 9_000));
        assertFalse(active.vouchesFor(1_000 - skew - 1, 9_000), "signed before the session was added");

        // A retired session's signatures count up to the revocation, by their signed time
        assertTrue(retired.vouchesFor(5_000, 9_000));
        assertFalse(retired.vouchesFor(5_001, 9_000));

        // A thief chooses the time, so a compromised session counts only for what this device stored before the revocation
        assertFalse(compromised.vouchesFor(4_000, 6_000), "backdated by a thief");
        assertTrue(compromised.vouchesFor(4_000, 4_500));
    }

    /**
     * Signs an entry again with another time.
     */
    private static AccountLogEntry dated(AccountLogEntry entry, long time, SigningKeyPair signer)
    {
        AccountLogEntry unsigned = new AccountLogEntry(entry.address(), entry.seq(), entry.prev(), entry.type(), entry.key(), entry.kexKey(),
                entry.members(), entry.blocksHead(), entry.revocationsHead(), entry.chainFrom(), entry.compromised(), time, entry.signer(), new byte[0]);
        return new AccountLogEntry(entry.address(), entry.seq(), entry.prev(), entry.type(), entry.key(), entry.kexKey(), entry.members(),
                entry.blocksHead(), entry.revocationsHead(), entry.chainFrom(), entry.compromised(), time, entry.signer(), signer.sign(unsigned.tbs()));
    }

    /**
     * Creates an initial account state for the test account address using a genesis log entry
     * signed by the supplied account key pair.
     *
     * @param account the signing key pair used to create the genesis account log entry
     * @return the account state reconstructed from the genesis log entry
     */
    private static AccountState genesis(SigningKeyPair account)
    {
        return AccountState.replay(ADDRESS, List.of(AccountLogEntry.genesis(ADDRESS, account, SyncCryptography.accountKexKeyPair(ADDRESS, account).publicKey())));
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
        byte[] secret = SyncCryptography.generateRootSecret();
        int number = state.getGenerations().size() + 1;
        return AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.GENERATION,
                SyncCryptography.encryptionKeyPair(ADDRESS, number, secret).publicKey(), null, members, signer);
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
