package net.nosial.socialbox.client.integration.core;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.Transparency;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.objects.transparency.TransparencyHead;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.SyncMethods;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Heartbeat;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.sync.SyncEntry;
import net.nosial.socialbox.objects.sync.SyncWrite;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.nosial.socialbox.client.objects.IdentityFile;

public class MaliciousServerTest extends SocialboxTestCase
{
    private static final String NOTES = "test.notes";

    @Test
    public void testPlantedKeyBox()
    {
        TestUser user = this.register("planted", this.home);
        SocialboxClient client = user.client();
        AccountState state = client.resolveOwnState();
        SessionIdentity session = client.getSessionIdentity();
        SyncCryptography.Secrets planted = SyncCryptography.Secrets.generate();

        KeyBox box = SyncCryptography.sealKeyBox(user.address(), session.signingKeyPair().publicKey(), session.kexKeyPair().publicKey(), state.getCurrentGeneration().number(), planted);
        assertCryptography(() -> SyncCryptography.openKeyBox(state, box, session.kexKeyPair()));
    }

    @Test
    public void testInjectedRecord()
    {
        TestUser user = this.register("inject", this.remote);
        SocialboxClient client = user.client();
        client.sync().put(NOTES, "real", new byte[]{1});

        byte[] indexKey = client.requireKeyRing().indexKey();
        long generation = client.requireKeyRing().getGeneration();
        byte[] id = SyncCryptography.recordId(indexKey, NOTES, "injected");
        byte[] sealed = SyncCryptography.sealRecord(client.requireKeyRing().syncKey(generation), user.address(), id, 1, generation,
                new SyncEntry(NOTES, "injected", new byte[]{2}));
        client.sync().put(List.of(new SyncWrite(id, 0, generation, sealed)));

        SocialboxClient other = this.signIn(user.identity());
        assertVerification(VerificationException.Reason.INTEGRITY, () -> other.sync().pull());
    }

    @Test
    public void testRolledBackCollection(@TempDir Path directory) throws IOException
    {
        TestUser user = this.register("rollback", this.home);
        user.client().openHistory(directory);
        user.client().sync().put(NOTES, "a", new byte[]{1});
        user.client().sync().pull();
        SessionFile session = user.client().exportSession(true);
        Map<String, Long> newer = new HashMap<>(session.syncHeads());
        newer.put(NOTES, newer.get(NOTES) + 5);
        SessionFile sawMore = new SessionFile(session.address(), session.domain(), session.transport(), session.sessionUuid(),
                session.clientToServerKey(), session.serverToClientKey(), session.seq(), session.identityKey(), session.encryptionKey(),
                session.rootSecrets(), newer, session.logHead(), session.clientName(), session.clientVersion(), null);
        user.client().close();

        SocialboxClient restored = this.track(SocialboxClient.restore(sawMore, null));
        restored.openHistory(directory);
        assertNotNull(restored.sync().loadReplica());
        assertVerification(VerificationException.Reason.INTEGRITY, () -> restored.sync().get(NOTES, "a"));
        assertVerification(VerificationException.Reason.INTEGRITY, () -> restored.sync().pull());
    }

    @Test
    public void testNewSessionNoticesARollback()
    {
        TestUser user = this.register("newrollback", this.home);
        SocialboxClient client = user.client();
        client.sync().put(NOTES, "a", new byte[]{1});
        client.rotateRootSecret(List.of());
        SocialboxClient honest = this.signIn(user.identity());
        honest.requireKeyRing();
        honest.sync().pull();
        assertTrue(honest.sync().head(NOTES) > 0);

        long head = client.sync().head(NOTES);
        honest.sync().expect(Map.of(NOTES, head + 1));
        assertVerification(VerificationException.Reason.INTEGRITY, () -> honest.sync().pull());
        honest.sync().expect(Map.of(NOTES, head));
        honest.sync().pull();

        SessionIdentity phone = SessionIdentity.generate(user.address());
        client.settings().appendAccountLog(List.of(user.identity().addSession(client.resolveOwnState(), phone)));
        Heartbeat saw = Heartbeat.create(user.address(), phone.signingKeyPair(), "Phone", client.resolveOwnState().getHead(),
                List.of(new Heartbeat.CollectionHead(NOTES, head + 1, new byte[32])), null, false);
        client.sync().put(SyncMethods.SESSIONS, phone.signingKeyPair().publicKey().toString(), Codec.encode(Encoding.MSGPACK, saw));
        SocialboxClient late = this.signIn(user.identity());
        assertVerification(VerificationException.Reason.LOG_FORKED, () -> late.sync().pull());

        client.revokeSession(user.identity(), phone.signingKeyPair().publicKey(), true);
        SocialboxClient after = this.signIn(user.identity());
        after.sync().pull();
    }

    @Test
    public void testRolledBackLog()
    {
        TestUser user = this.register("logrollback", this.remote);
        SessionFile session = user.client().exportSession(true);
        AccountLogHead head = session.logHead();
        SessionFile sawMore = new SessionFile(session.address(), session.domain(), session.transport(), session.sessionUuid(),
                session.clientToServerKey(), session.serverToClientKey(), session.seq(), session.identityKey(), session.encryptionKey(),
                session.rootSecrets(), session.syncHeads(), new AccountLogHead(head.seq() + 3, new byte[32]), session.clientName(),
                session.clientVersion(), null);
        user.client().close();

        SocialboxClient restored = this.track(SocialboxClient.restore(sawMore, null));
        assertVerification(VerificationException.Reason.LOG_FORKED, restored::resolveOwnState);
    }

    @Test
    public void testForkRevealedByHeartbeats()
    {
        TestUser user = this.register("fork", this.home);
        SocialboxClient a = user.client();
        SessionIdentity b = SessionIdentity.generate(user.address());
        a.settings().appendAccountLog(List.of(user.identity().addSession(a.resolveOwnState(), b)));
        AccountState state = a.resolveOwnState();

        Heartbeat other = Heartbeat.create(user.address(), b.signingKeyPair(), "Phone", new AccountLogHead(state.getSeq() + 2, new byte[32]), java.util.List.of(), null, false);
        a.sync().put(SyncMethods.SESSIONS, b.signingKeyPair().publicKey().toString(), Codec.encode(Encoding.MSGPACK, other));
        assertVerification(VerificationException.Reason.LOG_FORKED, a::maintainSessions);
    }

    @Test
    public void testSyncForkRevealedByHeartbeats()
    {
        TestUser user = this.register("branch", this.home);
        SocialboxClient a = user.client();
        SessionIdentity b = SessionIdentity.generate(user.address());
        a.settings().appendAccountLog(List.of(user.identity().addSession(a.resolveOwnState(), b)));
        AccountState state = a.resolveOwnState();
        a.maintainSessions();

        Heartbeat other = Heartbeat.create(user.address(), b.signingKeyPair(), "Phone", state.getHead(),
                List.of(new Heartbeat.CollectionHead(SyncMethods.SETTINGS, 9_999, new byte[32])), null, false);
        a.sync().put(SyncMethods.SESSIONS, b.signingKeyPair().publicKey().toString(), Codec.encode(Encoding.MSGPACK, other));
        assertVerification(VerificationException.Reason.LOG_FORKED, a::maintainSessions);
    }

    @Test
    public void testTransparency()
    {
        TestUser alice = this.register("open", this.home);
        TestUser bob = this.register("seen", this.remote);
        AccountState state = alice.client().resolveAccountState(bob.address());
        TransparencyHead known = alice.client().transparency().known(this.remote);
        assertNotNull(known);

        TransparencyProof proof = alice.client().originOf(this.remote).call(StandardMethod.TRANSPARENCY_GET_PROOF, Map.of("peer", bob.address()), TransparencyProof.class);
        assertTrue(Transparency.verify(proof, bob.address(), known.size(), known.historyRoot()));
        assertEquals(state.getSeq(), proof.seq());
        TransparencyProof altered = new TransparencyProof(proof.head(), proof.seq(), Cryptography.hash(new byte[]{1}), proof.map(), proof.history(), proof.consistency());
        assertFalse(Transparency.verify(altered, bob.address(), 0, null));
        assertFalse(Transparency.verify(proof, alice.address(), 0, null));

        SessionIdentity phone = SessionIdentity.generate(bob.address());
        bob.client().settings().appendAccountLog(List.of(bob.identity().addSession(bob.client().resolveOwnState(), phone)));
        alice.client().resolveAccountState(bob.address());
        assertTrue(alice.client().transparency().known(this.remote).size() > known.size());
    }

    @Test
    public void testServerCannotForgeTheAccountLog()
    {
        TestUser john = this.register("john", this.home);
        AccountState state = john.client().resolveAccountState(john.address());
        assertEquals(john.identity().accountKeyPair().publicKey(), state.getAccountKey());

        IdentityFile server = IdentityFile.generate(john.address());
        assertVerification(VerificationException.Reason.LOG_INVALID, () -> state.apply(server.addSession(state, SessionIdentity.generate(john.address()))));
    }
}
