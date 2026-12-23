package net.nosial.socialbox.client.integration.core;

import java.util.Arrays;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.KeyRing;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.ChatsMethods;
import net.nosial.socialbox.client.methods.SyncMethods;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Heartbeat;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.sync.KeyBox;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import net.nosial.socialbox.client.objects.IdentityFile;

public class KeyRotationTest extends SocialboxTestCase
{
    private static final String NOTES = "test.notes";

    @Test
    public void testRevokeWithOfflineSession()
    {
        TestUser user = this.register("rotate", this.home);
        SocialboxClient a = user.client();
        SocialboxClient b = this.signIn(user.identity());
        SocialboxClient c = this.signIn(user.identity());
        TypedKey cKey = c.getIdentityKeyPair().publicKey();

        // Include the new sessions in a generation of their own
        a.rotateRootSecret(List.of());
        AccountState state = a.resolveOwnState();
        assertEquals(2, state.getCurrentGeneration().number());
        assertTrue(state.getCurrentGeneration().includes(b.getIdentityKeyPair().publicKey()));
        assertTrue(state.getCurrentGeneration().includes(cKey));

        a.sync().put(NOTES, "before", "old".getBytes(StandardCharsets.UTF_8));

        SessionFile offline = b.exportSession(false);
        b.close();

        long cursor = a.sync().list(0, null).cursor();
        a.revokeSession(user.identity(), cKey);
        byte[] before = SyncCryptography.recordId(a.requireKeyRing().indexKey(), NOTES, "before");
        assertTrue(a.sync().list(cursor, null).items().stream().noneMatch(record -> Arrays.equals(before, record.recordId())), "A rotation rewrote the store");
        cursor = a.sync().list(cursor, null).cursor();

        state = a.resolveOwnState();
        assertEquals(3, state.getCurrentGeneration().number());
        assertFalse(state.getCurrentGeneration().includes(cKey));
        a.sync().put(NOTES, "after", "new".getBytes(StandardCharsets.UTF_8));
        assertEquals(3, a.sync().list(cursor, null).items().getFirst().generation());

        SocialboxClient returned = this.track(SocialboxClient.restore(offline, null));
        assertEquals("old", new String(returned.sync().get(NOTES, "before"), StandardCharsets.UTF_8));
        assertEquals("new", new String(returned.sync().get(NOTES, "after"), StandardCharsets.UTF_8));
        assertEquals(3, returned.requireKeyRing().getGeneration());

        SocialboxException cutOff = assertThrows(SocialboxException.class, c::ping);
        assertTrue(cutOff.getError() == StandardError.SESSION_EXPIRED || cutOff.getError() == StandardError.SESSION_NOT_FOUND);
    }

    @Test
    public void testSessionRotationAndExclusion()
    {
        TestUser user = this.register("exclude", this.remote);
        SocialboxClient a = user.client();
        SessionIdentity phoneKeys = SessionIdentity.generate(user.address());
        SessionIdentity tabletKeys = SessionIdentity.generate(user.address());
        a.settings().appendAccountLog(List.of(user.identity().addSession(a.resolveOwnState(), phoneKeys)));
        a.settings().appendAccountLog(List.of(user.identity().addSession(a.resolveOwnState(), tabletKeys)));
        a.rotateRootSecret(List.of());

        SocialboxClient phone = this.track(SocialboxClient.builder().session(phoneKeys).connect());
        SocialboxClient tablet = this.track(SocialboxClient.builder().session(tabletKeys).connect());
        phone.sync().put(NOTES, "shared", new byte[]{1});
        tablet.requireKeyRing();

        phone.rotateRootSecret(List.of(tabletKeys.signingKeyPair().publicKey()));
        eventually(() -> a.resolveOwnState().getCurrentGeneration().signer(), phoneKeys.signingKeyPair().publicKey()::equals);
        assertEquals(new String(new byte[]{1}), new String(a.sync().get(NOTES, "shared")));

        assertVerification(VerificationException.Reason.SESSION_EXCLUDED, tablet::requireKeyRing);
    }

    @Test
    public void testExportedKeySignsIn()
    {
        TestUser alice = this.register("alice", this.home);
        IdentityFile exported = IdentityFile.fromBytes(alice.client().exportIdentity(alice.identity()).export("passphrase"), "passphrase");
        assertFalse(exported.hostKeys().isEmpty());
        assertTrue(exported.logHead().seq() >= 0);

        SocialboxClient laptop = this.track(SocialboxClient.builder().identity(exported).challengeHandler(challengeHandler(null, null)).connect());
        assertTrue(laptop.getSessionState().authenticated());
        assertEquals(alice.address(), laptop.getSelf().address());
    }

    @Test
    public void testCopiedSessionFileHeals()
    {
        TestUser user = this.register("heals", this.home);
        SocialboxClient a = user.client();
        SocialboxClient laptop = this.signIn(user.identity());
        a.rotateRootSecret(List.of());
        laptop.requireKeyRing();
        SessionFile copied = laptop.exportSession(true);

        // The laptop goes on as usual, exporting its session and publishing a new box key now and then
        laptop.maintainSessions();
        laptop.exportSession(true);
        a.rotateRootSecret(List.of());
        laptop.invalidateOwnState();
        laptop.maintainSessions();
        a.rotateRootSecret(List.of());
        laptop.invalidateOwnState();
        AccountState state = laptop.resolveOwnState();
        assertEquals(4, state.getCurrentGeneration().number());

        KeyBox box = laptop.getKeyBox(false);
        List<String> stolen = new ArrayList<>(copied.boxKeys());
        stolen.add(copied.encryptionKey());
        for(String key : stolen)
        {
            assertCryptography(() -> SyncCryptography.openKeyBox(state, box, KeyExchangeKeyPair.fromPrivateString(key)));
        }

        assertEquals(4, laptop.requireKeyRing().getGeneration());
    }

    @Test
    public void testForeignBoxKeyIsReported()
    {
        TestUser user = this.register("copiedkey", this.home);
        SocialboxClient a = user.client();
        a.maintainSessions();
        Heartbeat foreign = Heartbeat.create(user.address(), a.getIdentityKeyPair(), "Copy", a.resolveOwnState().getHead(), List.of(),
                KeyExchangeKeyPair.generate().publicKey(), false);
        a.sync().put(SyncMethods.SESSIONS, a.getIdentityKeyPair().publicKey().toString(), Codec.encode(Encoding.MSGPACK, foreign));
        assertVerification(VerificationException.Reason.SESSION_COPIED, a::maintainSessions);
    }

    @Test
    public void testOlderKeysAreKeptForEveryDevice()
    {
        TestUser user = this.register("kept", this.home);
        SocialboxClient a = user.client();
        SocialboxClient laptop = this.signIn(user.identity());
        a.sync().put(ChatsMethods.DRAFTS, "draft", "unsent".getBytes(StandardCharsets.UTF_8));
        a.rotateRootSecret(List.of());
        a.requireKeyRing().forgetOlderVaults();
        AccountState state = a.resolveOwnState();

        // Mail sealed to the first generation still opens, also on a device that joined with the second
        for(SocialboxClient device : List.of(a, laptop))
        {
            device.invalidateOwnState();
            device.requireKeyRing();
            device.sync().invalidate();
            assertEquals(state.getGeneration(1).encryptionKey(), device.encryptionKeyPair(1).publicKey());
            assertEquals("unsent", new String(device.sync().get(ChatsMethods.DRAFTS, "draft"), StandardCharsets.UTF_8));
        }

        // The root secrets alone open the record but not what it keeps
        Map<Long, byte[]> vaults = a.peekKeyRing().getVaults();
        assertEquals(Set.of(2L), vaults.keySet());
        for(byte[] stored : a.sync().replica().collections().get(ChatsMethods.DRAFTS).values())
        {
            KeyRing roots = new KeyRing(user.address(), a.peekKeyRing().getSecrets());
            for(SyncCryptography.KeptSeal seal : SyncCryptography.decodeKept(stored))
            {
                assertCryptography(() -> SyncCryptography.openKept(roots.keepKey(seal.generation()), user.address(), ChatsMethods.DRAFTS, "draft", seal));
            }
        }
    }

    @Test
    public void testInvalidRevocations()
    {
        TestUser user = this.register("badrevoke", this.home);
        TestUser other = this.register("other", this.home);
        IdentityFile forger = IdentityFile.generate(user.address());
        assertVerification(VerificationException.Reason.LOG_INVALID, () -> user.client().settings().revokeSession(forger,
                user.client().getSessionIdentity().signingKeyPair().publicKey()));
        assertVerification(VerificationException.Reason.LOG_INVALID, () -> user.client().settings().revokeSession(user.identity(),
                other.client().getSessionIdentity().signingKeyPair().publicKey()));
        assertTrue(user.client().ping());
        assertTrue(other.client().ping());
    }

    @Test
    public void testCopiedSecretsOpenNothingAfterTheRevocation()
    {
        TestUser user = this.register("copied", this.home);
        SocialboxClient a = user.client();
        SocialboxClient stolen = this.signIn(user.identity());
        a.rotateRootSecret(List.of());
        stolen.requireKeyRing();

        // A thief copies the stolen device's secrets before the owner revokes it
        SessionFile copied = stolen.exportSession(true);
        a.revokeSession(user.identity(), stolen.getIdentityKeyPair().publicKey(), true);
        long generation = a.resolveOwnState().getCurrentGeneration().number();
        a.sync().put(NOTES, "after", "new".getBytes(StandardCharsets.UTF_8));

        KeyRing ring = new KeyRing(user.address(), copied.rootSecrets());
        assertTrue(ring.getGeneration() < generation, "The revocation starts a generation the stolen device never held");
        assertCryptography(() -> ring.syncKey(generation));
        assertNull(ring.deliverySecret(generation));
        assertThrows(SocialboxException.class, stolen::ping);
    }
}
