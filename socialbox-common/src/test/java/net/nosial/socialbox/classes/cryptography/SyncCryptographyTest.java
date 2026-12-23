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
import java.util.Map;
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

        List<SyncCryptography.Secrets> secrets = new ArrayList<>();
        for(int i = 1; i <= 3; i++)
        {
            SyncCryptography.Secrets secret = SyncCryptography.Secrets.generate();
            secrets.add(secret);
            state = state.apply(SyncCryptography.generationEntry(state, ADDRESS, ADDRESS, secret, List.of(session.publicKey()), 0, session));
        }

        // Boxes carry only the newest secret; the chain unwinds the older ones
        List<RootLink> chain = new ArrayList<>();
        for(int i = 2; i <= 3; i++)
        {
            chain.add(SyncCryptography.sealRootLink(ADDRESS, i, secrets.get(i - 1).root(), secrets.get(i - 2).root(), ADDRESS, Map.of("test.notes", (long) i)));
        }

        KeyBox sealed = SyncCryptography.sealKeyBox(ADDRESS, session.publicKey(), sessionKex.publicKey(), 3, secrets.get(2));
        KeyBox box = new KeyBox(sealed.recipient(), sealed.generation(), sealed.box(), chain);
        assertEquals(SyncCryptography.KEY_BOX_LENGTH, box.box().wrappedKey().length);
        SyncCryptography.OpenedBox opened = SyncCryptography.openKeyBox(state, box, sessionKex);
        assertEquals(3, opened.roots().size());
        assertArrayEquals(secrets.get(2).vault(), opened.vault());
        assertEquals(Map.of("test.notes", 3L), opened.heads());

        RootLink newest = chain.getLast();
        for(byte[] heads : new byte[][]{null, chain.getFirst().heads()})
        {
            KeyBox stripped = new KeyBox(box.recipient(), 3, box.box(), List.of(chain.getFirst(), new RootLink(3, newest.sealed(), heads)));
            AccountState shown = state;
            assertCryptography(() -> SyncCryptography.openKeyBox(shown, stripped, sessionKex));
        }

        RootLink elsewhere = SyncCryptography.sealRootLink(ADDRESS, 3, secrets.get(2).root(), secrets.get(1).root(), PeerAddress.parse("john@example.net"),
                Map.of("test.notes", 9L));
        assertEquals(Map.of(), SyncCryptography.openKeyBox(state, new KeyBox(box.recipient(), 3, box.box(), List.of(chain.getFirst(), elsewhere)), sessionKex).heads());
        for(int i = 0; i < 3; i++)
        {
            assertArrayEquals(secrets.get(i).root(), opened.roots().get(i));
        }

        KeyBox accountSealed = SyncCryptography.sealKeyBox(ADDRESS, accountKex.publicKey(), accountKex.publicKey(), 3, secrets.get(2));
        assertEquals(3, SyncCryptography.openKeyBox(state, new KeyBox(accountSealed.recipient(), 3, accountSealed.box(), chain), accountKex).roots().size());

        List<byte[]> roots = secrets.stream().map(SyncCryptography.Secrets::root).toList();
        KeyBox kept = SyncCryptography.sealKeptBox(state, roots, secrets.get(2).vault(), Map.of("test.notes", 3L));
        SyncCryptography.OpenedBox own = SyncCryptography.openKeyBox(state, kept, accountKex);
        assertArrayEquals(secrets.getFirst().root(), own.roots().getFirst());
        assertArrayEquals(secrets.get(2).vault(), own.vault());
        assertEquals(Map.of("test.notes", 3L), own.heads());
        AccountState keptState = state;
        assertCryptography(() -> SyncCryptography.openKeyBox(keptState, kept, sessionKex));

        AccountState finalState = state;
        KeyBox planted = SyncCryptography.sealKeyBox(ADDRESS, session.publicKey(), sessionKex.publicKey(), 3, SyncCryptography.Secrets.generate());
        assertCryptography(() -> SyncCryptography.openKeyBox(finalState, new KeyBox(planted.recipient(), 3, planted.box(), chain), sessionKex));
        for(SyncCryptography.Secrets half : List.of(new SyncCryptography.Secrets(secrets.get(2).root(), Cryptography.randomBytes(32)),
                new SyncCryptography.Secrets(SyncCryptography.generateRootSecret(), secrets.get(2).vault())))
        {
            KeyBox mixed = SyncCryptography.sealKeyBox(ADDRESS, session.publicKey(), sessionKex.publicKey(), 3, half);
            assertCryptography(() -> SyncCryptography.openKeyBox(finalState, new KeyBox(mixed.recipient(), 3, mixed.box(), chain), sessionKex));
        }

        List<RootLink> forged = List.of(chain.getFirst(), SyncCryptography.sealRootLink(ADDRESS, 3, secrets.get(2).root(), SyncCryptography.generateRootSecret(),
                ADDRESS, Map.of()));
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
        SyncCryptography.Secrets secret = null;
        int generations = 300;
        for(int i = 1; i <= generations; i++)
        {
            secret = SyncCryptography.Secrets.generate();
            state = state.apply(SyncCryptography.generationEntry(state, ADDRESS, ADDRESS, secret, List.of(session.publicKey()), 0, session));
            if(previous != null)
            {
                chain.add(SyncCryptography.sealRootLink(ADDRESS, i, secret.root(), previous, ADDRESS, Map.of()));
            }

            previous = secret.root();
        }

        KeyBox sealed = SyncCryptography.sealKeyBox(ADDRESS, session.publicKey(), sessionKex.publicKey(), generations, secret);
        assertEquals(SyncCryptography.KEY_BOX_LENGTH, sealed.box().wrappedKey().length);
        assertEquals(generations, SyncCryptography.openKeyBox(state, new KeyBox(sealed.recipient(), generations, sealed.box(), chain), sessionKex).roots().size());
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
        SyncCryptography.Secrets first = SyncCryptography.Secrets.generate();
        state = state.apply(SyncCryptography.generationEntry(state, ADDRESS, ADDRESS, first, List.of(session.publicKey()), 0, session));
        AccountState broken = state.apply(AccountLogEntry.generation(state, ADDRESS, KeyExchangeKeyPair.generate().publicKey(), new byte[32],
                List.of(session.publicKey()), 0, session));

        assertVerification(VerificationException.Reason.LOG_INVALID, () -> broken.apply(AccountLogEntry.generation(broken, ADDRESS,
                KeyExchangeKeyPair.generate().publicKey(), new byte[32], List.of(session.publicKey()), 1, session)));
        SyncCryptography.GenerationDraft draft = SyncCryptography.draftGeneration(ADDRESS, broken, List.of(), Set.of(), first.root(), 1, account, Map.of(), false, Map.of());
        AccountState recovered = broken.apply(draft.entries());
        assertFalse(recovered.isLive(2));
        assertTrue(recovered.isLive(1) && recovered.isLive(3));

        KeyBox box = draft.boxes().getFirst();
        List<byte[]> opened = SyncCryptography.openKeyBox(recovered, new KeyBox(box.recipient(), 3, box.box(), List.of(draft.link())), sessionKex).roots();
        assertEquals(3, opened.size());
        assertArrayEquals(first.root(), opened.get(0));
        assertNull(opened.get(1));
        SyncCryptography.verifySecrets(recovered, opened);
    }

    @Test
    public void testBoxesGoToThePublishedKeys()
    {
        SigningKeyPair account = SigningKeyPair.generate();
        KeyExchangeKeyPair accountKex = SyncCryptography.accountKexKeyPair(ADDRESS, account);
        SigningKeyPair session = SigningKeyPair.generate();
        KeyExchangeKeyPair logged = KeyExchangeKeyPair.generate();
        KeyExchangeKeyPair published = KeyExchangeKeyPair.generate();
        AccountState empty = AccountState.replay(ADDRESS, List.of(AccountLogEntry.genesis(ADDRESS, account, accountKex.publicKey())));
        AccountState state = empty.apply(AccountLogEntry.create(empty, ADDRESS, AccountLogEntryType.SESSION_ADD, session.publicKey(), logged.publicKey(), null, account));
        SyncCryptography.GenerationDraft draft = SyncCryptography.draftGeneration(ADDRESS, state, List.of(), Set.of(), null, 0, session,
                Map.of(session.publicKey(), published.publicKey()), false, Map.of());
        AccountState started = state.apply(draft.entries());
        KeyBox box = draft.boxes().getFirst();
        assertArrayEquals(draft.secrets().vault(), SyncCryptography.openKeyBox(started, box, published).vault());
        assertCryptography(() -> SyncCryptography.openKeyBox(started, box, logged));
    }

    @Test
    public void testKeptValues()
    {
        byte[] first = Cryptography.randomBytes(32);
        byte[] second = Cryptography.randomBytes(32);
        byte[] value = "a chat key".getBytes();
        List<SyncCryptography.KeptSeal> seals = SyncCryptography.decodeKept(SyncCryptography.encodeKept(List.of(
                SyncCryptography.sealKept(first, ADDRESS, 1, "chats.direct", "a", value), SyncCryptography.sealKept(second, ADDRESS, 2, "chats.direct", "a", value))));
        assertEquals(List.of(1L, 2L), seals.stream().map(SyncCryptography.KeptSeal::generation).toList());
        assertArrayEquals(value, SyncCryptography.openKept(first, ADDRESS, "chats.direct", "a", seals.getFirst()));
        assertArrayEquals(value, SyncCryptography.openKept(second, ADDRESS, "chats.direct", "a", seals.getLast()));
        assertCryptography(() -> SyncCryptography.openKept(second, ADDRESS, "chats.direct", "a", seals.getFirst()));
        assertCryptography(() -> SyncCryptography.openKept(first, ADDRESS, "chats.direct", "b", seals.getFirst()));
        assertCryptography(() -> SyncCryptography.openKept(first, ADDRESS, "chats.direct", "a", new SyncCryptography.KeptSeal(2, seals.getFirst().sealed())));
        assertTrue(SyncCryptography.decodeKept(new byte[]{1, 2, 3}).isEmpty());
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
                List.of(new Heartbeat.CollectionHead("core.contacts", 4, new byte[32])), KeyExchangeKeyPair.generate().publicKey(), false);
        assertTrue(heartbeat.verifySignature());
        Heartbeat backdated = new Heartbeat(heartbeat.address(), heartbeat.signingKey(), heartbeat.label(), heartbeat.lastActive() + 1000,
                heartbeat.logSeq(), heartbeat.logHash(), heartbeat.sync(), heartbeat.kexKey(), false, heartbeat.signer(), heartbeat.signature());
        assertFalse(backdated.verifySignature());
        Heartbeat hidden = new Heartbeat(heartbeat.address(), heartbeat.signingKey(), heartbeat.label(), heartbeat.lastActive(), heartbeat.logSeq(),
                heartbeat.logHash(), List.of(), heartbeat.kexKey(), false, heartbeat.signer(), heartbeat.signature());
        assertFalse(hidden.verifySignature());
        Heartbeat redirected = new Heartbeat(heartbeat.address(), heartbeat.signingKey(), heartbeat.label(), heartbeat.lastActive(), heartbeat.logSeq(),
                heartbeat.logHash(), heartbeat.sync(), KeyExchangeKeyPair.generate().publicKey(), false, heartbeat.signer(), heartbeat.signature());
        assertFalse(redirected.verifySignature());
        Heartbeat claimed = new Heartbeat(heartbeat.address(), heartbeat.signingKey(), heartbeat.label(), heartbeat.lastActive(), heartbeat.logSeq(),
                heartbeat.logHash(), heartbeat.sync(), heartbeat.kexKey(), true, heartbeat.signer(), heartbeat.signature());
        assertFalse(claimed.verifySignature());
    }
}
