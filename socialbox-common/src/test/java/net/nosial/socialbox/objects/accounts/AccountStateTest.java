package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import org.junit.jupiter.api.Test;

import java.util.List;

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
                KeyExchangeKeyPair.generate().publicKey(), entry.members(), null, null, 0, entry.time(), entry.signer(), entry.signature());
        assertInvalid(() -> state.apply(changed));

        AccountState next = state.apply(entry);
        assertInvalid(() -> next.apply(entry));

        AccountLogEntry otherAccount = AccountLogEntry.genesis(PeerAddress.parse("jane@example.com"), account,
                KeyExchangeKeyPair.generate().publicKey());
        assertInvalid(() -> AccountState.replay(ADDRESS, List.of(otherAccount)));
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
                entry.members(), null, null, 0, future, entry.signer(), new byte[0]);
        AccountLogEntry dated = new AccountLogEntry(entry.address(), entry.seq(), entry.prev(), entry.type(), entry.key(), entry.kexKey(),
                entry.members(), null, null, 0, future, entry.signer(), account.sign(unsigned.tbs()));
        assertInvalid(() -> state.apply(dated));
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
