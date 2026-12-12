package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Heartbeat;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.sync.RootLink;
import net.nosial.socialbox.objects.sync.SyncEntry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;
import static net.nosial.socialbox.ErrorAssert.assertVerification;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SyncCryptographyTest
{
    private static final PeerAddress ADDRESS = PeerAddress.parse("john@example.com");

    @Test
    public void testKeyBoxes()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        KeyExchangeKeyPair accountKex = SyncCryptography.accountKexKeyPair(ADDRESS, account);
        SigningKeyPair session = SigningKeyPair.generate();
        KeyExchangeKeyPair sessionKex = KeyExchangeKeyPair.generate();
        AccountState state = AccountState.replay(ADDRESS, List.of(AccountLogEntry.genesis(ADDRESS, account, accountKex.publicKey())));
        state = state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_ADD, session.publicKey(), sessionKex.publicKey(), null, account));

        List<byte[]> secrets = new ArrayList<>();
        for(int i = 1; i <= 3; i++)
        {
            byte[] secret = SyncCryptography.generateRootSecret();
            secrets.add(secret);
            state = state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.GENERATION,
                    SyncCryptography.encryptionKeyPair(ADDRESS, i, secret).publicKey(), null, List.of(session.publicKey()), session));
        }

        // Boxes carry only the newest secret; the chain unwinds the older ones
        List<RootLink> chain = new ArrayList<>();
        for(int i = 2; i <= 3; i++)
        {
            chain.add(SyncCryptography.sealRootLink(ADDRESS, i, secrets.get(i - 1), secrets.get(i - 2)));
        }

        KeyBox sealed = SyncCryptography.sealKeyBox(ADDRESS, session.publicKey(), sessionKex.publicKey(), 3, secrets.get(2));
        KeyBox box = new KeyBox(sealed.recipient(), sealed.generation(), sealed.box(), chain);
        assertEquals(SyncCryptography.KEY_BOX_LENGTH, box.box().wrappedKey().length);
        List<byte[]> opened = SyncCryptography.openKeyBox(state, box, sessionKex);
        assertEquals(3, opened.size());
        for(int i = 0; i < 3; i++)
        {
            assertArrayEquals(secrets.get(i), opened.get(i));
        }

        KeyBox accountSealed = SyncCryptography.sealKeyBox(ADDRESS, accountKex.publicKey(), accountKex.publicKey(), 3, secrets.get(2));
        assertEquals(3, SyncCryptography.openKeyBox(state, new KeyBox(accountSealed.recipient(), 3, accountSealed.box(), chain), accountKex).size());

        // A planted secret, a forged or missing link, a box for someone else and a relabeled box are all refused
        AccountState finalState = state;
        KeyBox planted = SyncCryptography.sealKeyBox(ADDRESS, session.publicKey(), sessionKex.publicKey(), 3, SyncCryptography.generateRootSecret());
        assertCryptography(() -> SyncCryptography.openKeyBox(finalState, new KeyBox(planted.recipient(), 3, planted.box(), chain), sessionKex));
        List<RootLink> forged = List.of(chain.getFirst(), SyncCryptography.sealRootLink(ADDRESS, 3, secrets.get(2), SyncCryptography.generateRootSecret()));
        assertCryptography(() -> SyncCryptography.openKeyBox(finalState, new KeyBox(box.recipient(), 3, box.box(), forged), sessionKex));
        assertCryptography(() -> SyncCryptography.openKeyBox(finalState, new KeyBox(box.recipient(), 3, box.box(), List.of(chain.getLast())), sessionKex));
        assertCryptography(() -> SyncCryptography.openKeyBox(finalState, box, KeyExchangeKeyPair.generate()));
        KeyBox relabeled = new KeyBox(account.publicKey(), box.generation(), box.box(), chain);
        assertCryptography(() -> SyncCryptography.openKeyBox(finalState, relabeled, sessionKex));
        KeyBox truncated = new KeyBox(box.recipient(), box.generation(), new SealedKey(ADDRESS, box.box().encapsulation(), Arrays.copyOf(box.box().wrappedKey(), 20)), chain);
        assertCryptography(() -> SyncCryptography.openKeyBox(finalState, truncated, sessionKex));
    }

    @Test
    public void testKeyBoxSizeIsConstant()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        KeyExchangeKeyPair accountKex = SyncCryptography.accountKexKeyPair(ADDRESS, account);
        SigningKeyPair session = SigningKeyPair.generate();
        KeyExchangeKeyPair sessionKex = KeyExchangeKeyPair.generate();
        AccountState state = AccountState.replay(ADDRESS, List.of(AccountLogEntry.genesis(ADDRESS, account, accountKex.publicKey())));
        state = state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_ADD, session.publicKey(), sessionKex.publicKey(),
                null, account));
        List<RootLink> chain = new ArrayList<>();
        byte[] previous = null;
        byte[] secret = null;
        int generations = 300;
        for(int i = 1; i <= generations; i++)
        {
            secret = SyncCryptography.generateRootSecret();
            state = state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.GENERATION,
                    SyncCryptography.encryptionKeyPair(ADDRESS, i, secret).publicKey(), null, List.of(session.publicKey()), session));
            if(previous != null)
            {
                chain.add(SyncCryptography.sealRootLink(ADDRESS, i, secret, previous));
            }

            previous = secret;
        }

        KeyBox sealed = SyncCryptography.sealKeyBox(ADDRESS, session.publicKey(), sessionKex.publicKey(), generations, secret);
        assertEquals(SyncCryptography.KEY_BOX_LENGTH, sealed.box().wrappedKey().length);
        assertEquals(generations, SyncCryptography.openKeyBox(state, new KeyBox(sealed.recipient(), generations, sealed.box(), chain), sessionKex).size());
    }

    @Test
    public void testAccountKeyStepsOverABrokenGeneration()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        KeyExchangeKeyPair accountKex = SyncCryptography.accountKexKeyPair(ADDRESS, account);
        SigningKeyPair session = SigningKeyPair.generate();
        KeyExchangeKeyPair sessionKex = KeyExchangeKeyPair.generate();
        AccountState state = AccountState.replay(ADDRESS, List.of(AccountLogEntry.genesis(ADDRESS, account, accountKex.publicKey())));
        state = state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.SESSION_ADD, session.publicKey(), sessionKex.publicKey(), null, account));
        byte[] first = SyncCryptography.generateRootSecret();
        state = state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.GENERATION,
                SyncCryptography.encryptionKeyPair(ADDRESS, 1, first).publicKey(), null, List.of(session.publicKey()), session));
        // Generation 2 names a key whose secret nobody was given, as a session that made up its boxes would
        AccountState broken = state.apply(AccountLogEntry.create(state, ADDRESS, AccountLogEntryType.GENERATION,
                KeyExchangeKeyPair.generate().publicKey(), null, List.of(session.publicKey()), session));

        // A session cannot step over generations, the account key can
        assertVerification(VerificationException.Reason.LOG_INVALID, () -> broken.apply(AccountLogEntry.create(broken, ADDRESS, AccountLogEntryType.GENERATION,
                KeyExchangeKeyPair.generate().publicKey(), null, List.of(session.publicKey()), null, null, 1, session)));
        SyncCryptography.GenerationDraft draft = SyncCryptography.draftGeneration(ADDRESS, broken, List.of(), Set.of(), first, 1, account);
        AccountState recovered = broken.apply(draft.entries());
        assertFalse(recovered.isLive(2));
        assertTrue(recovered.isLive(1) && recovered.isLive(3));

        KeyBox box = draft.boxes().getFirst();
        List<byte[]> opened = SyncCryptography.openKeyBox(recovered, new KeyBox(box.recipient(), 3, box.box(), List.of(draft.link())), sessionKex);
        assertEquals(3, opened.size());
        assertArrayEquals(first, opened.get(0));
        assertNull(opened.get(1));
        SyncCryptography.verifySecrets(recovered, opened);
    }

    @Test
    public void testPadding()
    {
        assertEquals(256, SyncCryptography.bucketSize(0));
        assertEquals(256, SyncCryptography.bucketSize(252));
        assertEquals(512, SyncCryptography.bucketSize(253));
        assertEquals(4096, SyncCryptography.bucketSize(3000));
        byte[] value = "hello".getBytes();
        assertArrayEquals(value, SyncCryptography.unpad(SyncCryptography.pad(value)));

        byte[] tampered = SyncCryptography.pad(value);
        tampered[100] = 1;
        assertCryptography(() -> SyncCryptography.unpad(tampered));

        assertTrue(SyncCryptography.isWellFormedSealedValue(256 + Cryptography.SEAL_OVERHEAD, 1 << 20));
        assertFalse(SyncCryptography.isWellFormedSealedValue(300 + Cryptography.SEAL_OVERHEAD, 1 << 20));
        assertFalse(SyncCryptography.isWellFormedSealedValue(128 + Cryptography.SEAL_OVERHEAD, 1 << 20));
        assertFalse(SyncCryptography.isWellFormedSealedValue((1 << 21) + Cryptography.SEAL_OVERHEAD, 1 << 20));
    }

    @Test
    public void testRecordSealing()
    {
        byte[] key = SyncCryptography.syncKey(ADDRESS, 1, SyncCryptography.generateRootSecret());
        byte[] index = SyncCryptography.indexKey(ADDRESS, SyncCryptography.generateRootSecret());
        byte[] id = SyncCryptography.recordId(index, "core.contacts", "jane@example.com");
        assertEquals(SyncCryptography.RECORD_ID_LENGTH, id.length);
        SyncEntry entry = new SyncEntry("core.contacts", "jane@example.com", "{}".getBytes());
        byte[] sealed = SyncCryptography.sealRecord(key, ADDRESS, id, 3, 1, entry);
        assertTrue(SyncCryptography.isWellFormedSealedValue(sealed.length, 1 << 20));

        SyncEntry opened = SyncCryptography.openRecord(key, ADDRESS, id, 3, 1, sealed);
        assertEquals(entry.collection(), opened.collection());
        assertEquals(entry.name(), opened.name());
        assertArrayEquals(entry.value(), opened.value());

        assertCryptography(() -> SyncCryptography.openRecord(key, ADDRESS, id, 2, 1, sealed));
        assertCryptography(() -> SyncCryptography.openRecord(key, ADDRESS, id, 3, 2, sealed));
        assertCryptography(() -> SyncCryptography.openRecord(key, ADDRESS, SyncCryptography.recordId(index, "a", "b"), 3, 1, sealed));
    }

    @Test
    public void testDigest()
    {
        byte[] index = SyncCryptography.indexKey(ADDRESS, SyncCryptography.generateRootSecret());
        byte[] a = SyncCryptography.recordId(index, "c", "a");
        byte[] b = SyncCryptography.recordId(index, "c", "b");
        byte[] both = SyncCryptography.digestAdd(SyncCryptography.digestAdd(new byte[0], SyncCryptography.digestTerm(index, a, 1)), SyncCryptography.digestTerm(index, b, 1));
        byte[] reversed = SyncCryptography.digestAdd(SyncCryptography.digestAdd(new byte[0], SyncCryptography.digestTerm(index, b, 1)), SyncCryptography.digestTerm(index, a, 1));
        assertArrayEquals(both, reversed);

        // Updating a to revision 2 in O(1) equals recomputing
        byte[] updated = SyncCryptography.digestAdd(SyncCryptography.digestSubtract(both, SyncCryptography.digestTerm(index, a, 1)), SyncCryptography.digestTerm(index, a, 2));
        byte[] recomputed = SyncCryptography.digestAdd(SyncCryptography.digestAdd(new byte[0], SyncCryptography.digestTerm(index, a, 2)), SyncCryptography.digestTerm(index, b, 1));
        assertArrayEquals(updated, recomputed);
        assertFalse(Arrays.equals(updated, both));
        assertFalse(Arrays.equals(SyncCryptography.digestSubtract(both, SyncCryptography.digestTerm(index, b, 1)), both));
    }

    @Test
    public void testHeartbeat()
    {
        SigningKeyPair session = SigningKeyPair.generate();
        Heartbeat heartbeat = Heartbeat.create(ADDRESS, session, "Laptop", new AccountLogHead(3, new byte[32]),
                List.of(new Heartbeat.CollectionHead("core.contacts", 4, new byte[32])));
        assertTrue(heartbeat.verifySignature());
        Heartbeat backdated = new Heartbeat(heartbeat.address(), heartbeat.signingKey(), heartbeat.label(), heartbeat.lastActive() + 1000,
                heartbeat.logSeq(), heartbeat.logHash(), heartbeat.sync(), heartbeat.signer(), heartbeat.signature());
        assertFalse(backdated.verifySignature());
        Heartbeat hidden = new Heartbeat(heartbeat.address(), heartbeat.signingKey(), heartbeat.label(), heartbeat.lastActive(), heartbeat.logSeq(),
                heartbeat.logHash(), List.of(), heartbeat.signer(), heartbeat.signature());
        assertFalse(hidden.verifySignature());
    }
}
