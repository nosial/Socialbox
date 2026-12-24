package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.interfaces.ChallengeHandlerInterface;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.RecoveryCode;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.InputType;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MoveTest extends SocialboxTestCase
{
    private static final String NOTES = "test.notes";

    @Test
    public void testMoveKeepsTheAccount()
    {
        TestUser alice = this.register("alice", this.home);
        alice.client().sync().put(NOTES, "diary", "dear diary".getBytes(StandardCharsets.UTF_8));
        AccountState before = alice.client().resolveOwnState();
        PeerAddress next = randomAddress("alice", this.remote);

        SocialboxClient moved = this.track(alice.client().moving().moveTo(alice.identity(), next, registrationHandler(next.domain())));
        AccountState after = moved.resolveOwnState();

        assertEquals(next, after.getAddress());
        assertArrayEquals(before.getAccountId(), after.getAccountId());
        assertEquals(before.getOrigin(), after.getOrigin());
        assertEquals(before.getAccountKey(), after.getAccountKey());
        assertEquals(alice.client().getIdentityKeyPair().publicKey(), moved.getIdentityKeyPair().publicKey());

        assertArrayEquals("dear diary".getBytes(StandardCharsets.UTF_8), moved.sync().get(NOTES, "diary"));
    }

    @Test
    public void testMoveKeepsWhatAnotherDeviceAdded()
    {
        TestUser alice = this.register("alice", this.home);
        alice.client().resolveOwnState();
        SocialboxClient other = this.signIn(alice.identity());
        PeerAddress next = randomAddress("alice", this.remote);

        SocialboxClient moved = this.track(alice.client().moving().moveTo(alice.identity(), next, registrationHandler(next.domain())));
        assertEquals(SessionStatus.ACTIVE, moved.resolveOwnState().getSessionStatus(other.getIdentityKeyPair().publicKey()));
    }

    @Test
    public void testOldServerPointsToTheNewAddress()
    {
        TestUser alice = this.register("alice", this.home);
        alice.client().resolveOwnState();
        PeerAddress next = randomAddress("alice", this.remote);
        this.track(alice.client().moving().moveTo(alice.identity(), next, registrationHandler(next.domain())));

        TestUser carol = this.register("carol", this.third);
        Peer peer = carol.client().resolvePeer(alice.address());
        assertEquals(next, peer.movedTo());

        assertThrows(SocialboxException.class, () -> this.signIn(alice.identity()));
        IdentityFile squatter = IdentityFile.generate(alice.address());
        assertThrows(SocialboxException.class, () -> this.track(SocialboxClient.builder().identity(squatter).recoveryKey(RecoveryCode.generate().publicKey())
                .challengeHandler(registrationHandler(this.home)).connect()));
    }

    @Test
    public void testMoveTakesRootSecretsThisDeviceLacked()
    {
        TestUser alice = this.register("alice", this.home);
        alice.client().sync().put(NOTES, "diary", "dear diary".getBytes(StandardCharsets.UTF_8));
        SocialboxClient other = this.signIn(alice.identity());
        other.rotateRootSecret(List.of());
        PeerAddress next = randomAddress("alice", this.remote);

        SocialboxClient moved = this.track(alice.client().moving().moveTo(alice.identity(), next, registrationHandler(next.domain())));
        assertEquals(moved.resolveOwnState().getGenerations().size(), moved.requireKeyRing().getGeneration());
        assertArrayEquals("dear diary".getBytes(StandardCharsets.UTF_8), moved.sync().get(NOTES, "diary"));
    }

    @Test
    public void testUnreportedMoveStillEndsTheOldAccount()
    {
        TestUser alice = this.register("alice", this.home);
        SocialboxClient other = this.signIn(alice.identity());
        PeerAddress next = randomAddress("alice", this.remote);
        List<AccountLogEntry> log = movedLog(alice, next);
        SessionIdentity session = alice.client().getSessionIdentity();
        this.track(SocialboxClient.builder()
                .identity(alice.identity().movedTo(next))
                .session(new SessionIdentity(next, session.signingKeyPair(), session.kexKeyPair()))
                .importing(log, List.of(), alice.client().requireKeyRing().getSecrets(), Map.of())
                .challengeHandler(registrationHandler(this.remote))
                .connect());

        SocialboxClient anyone = this.anonymous(this.home, TransportType.TCP);
        assertEquals(next, eventually(() -> anyone.resolvePeer(alice.address()).movedTo(), next::equals));
        assertThrows(SocialboxException.class, () -> this.signIn(alice.identity()));
        assertThrows(SocialboxException.class, other::getSessionState);
    }

    @Test
    public void testAnUndoneMoveEndsAnUnfinishedImport()
    {
        TestUser alice = this.register("alice", this.home);
        SigningKeyPair recovery = SigningKeyPair.generate();
        alice.client().settings().appendAccountLog(List.of(AccountLogEntry.create(alice.client().resolveOwnState(), alice.address(),
                AccountLogEntryType.RECOVERY_KEY_SET, recovery.publicKey(), null, null, alice.identity().accountKeyPair())));
        PeerAddress next = randomAddress("alice", this.remote);
        List<AccountLogEntry> log = movedLog(alice, next);
        // The import stops at the display name, after the log is in
        ChallengeHandlerInterface handler = registrationHandler(this.remote);
        assertThrows(RuntimeException.class, () -> this.importLog(alice, next, log, challenge -> challenge.input().type() == InputType.TEXT &&
                challenge.flag() != SessionFlag.VER_INVITATION ? null : handler.answer(challenge)));

        IdentityFile fresh = IdentityFile.generate(alice.address());
        AccountState kept = AccountState.replay(log.getFirst().address(), log.subList(0, log.size() - 1));
        AccountLogEntry undo = AccountLogEntry.create(kept, alice.address(), AccountLogEntryType.ACCOUNT_KEY_ROTATE, fresh.accountKeyPair().publicKey(),
                fresh.accountKexKeyPair().publicKey(), null, recovery);
        prove(this.anonymous(this.remote, TransportType.TCP), next, undo);
        assertThrows(SocialboxException.class, () -> this.importLog(alice, next, log, handler));
    }

    private void importLog(TestUser user, PeerAddress next, List<AccountLogEntry> log, ChallengeHandlerInterface handler)
    {
        SessionIdentity session = user.client().getSessionIdentity();
        this.track(SocialboxClient.builder()
                .identity(user.identity().movedTo(next))
                .session(new SessionIdentity(next, session.signingKeyPair(), session.kexKeyPair()))
                .importing(log, List.of(), user.client().requireKeyRing().getSecrets(), Map.of())
                .challengeHandler(handler)
                .connect());
    }

    @Test
    public void testEntriesProveOnlyMovesWithoutASession()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser mallory = this.register("mallory", this.home);
        PeerAddress next = randomAddress("alice", this.remote);
        AccountState state = alice.client().resolveOwnState();
        AccountLogEntry move = AccountLogEntry.move(state, next, alice.identity().accountKeyPair());
        SocialboxClient anyone = this.anonymous(this.home, TransportType.TCP);

        AccountLogEntry forged = AccountLogEntry.move(state, next, mallory.identity().accountKeyPair());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> prove(anyone, alice.address(), forged));
        AccountLogEntry added = AccountLogEntry.create(state, alice.address(), AccountLogEntryType.RECOVERY_KEY_SET, SigningKeyPair.generate().publicKey(),
                null, null, alice.identity().accountKeyPair());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> prove(anyone, alice.address(), added));

        assertError(StandardError.PEER_NOT_FOUND, () -> prove(anyone, mallory.address(), move));
        assertError(StandardError.PEER_NOT_FOUND, () -> prove(anyone, randomAddress("nobody", this.home), move));
        assertNull(anyone.resolvePeer(alice.address()).movedTo());
        assertEquals(0, anyone.settings().appendAccountLog(alice.address(), List.of(alice.client().getOwnLog().getFirst()), List.of(), null, List.of()).seq(),
                "an old entry does not show how far the log went");

        prove(anyone, alice.address(), move);
        prove(anyone, alice.address(), move);
        assertEquals(next, anyone.resolvePeer(alice.address()).movedTo());
    }

    @Test
    @Servers(home = FunctionSet.MANAGEMENT)
    public void testAdministratorsReviveNoMovedAccount()
    {
        TestUser alice = this.register("alice", this.home);
        SocialboxClient operator = this.track(TestServers.manager(this.home));
        AccountLogEntry move = movedLog(alice, randomAddress("alice", this.remote)).getLast();
        assertTrue(operator.management().setAccountStatus(alice.address(), StandingStatus.DISABLED));
        prove(this.anonymous(this.home, TransportType.TCP), alice.address(), move);
        assertTrue(operator.management().setAccountStatus(alice.address(), StandingStatus.ACTIVE));
        assertThrows(SocialboxException.class, () -> this.signIn(alice.identity()));
        assertError(StandardError.CONFLICT, () -> operator.management().setAccountStatus(alice.address(), StandingStatus.ACTIVE));
    }

    private static void prove(SocialboxClient client, PeerAddress address, AccountLogEntry entry)
    {
        client.settings().appendAccountLog(address, List.of(entry), List.of(), null, List.of());
    }

    private static List<AccountLogEntry> movedLog(TestUser user, PeerAddress next)
    {
        user.client().invalidateOwnState();
        AccountState state = user.client().resolveOwnState();
        List<AccountLogEntry> log = new ArrayList<>(user.client().getOwnLog());
        log.add(AccountLogEntry.move(state, next, user.identity().accountKeyPair()));
        return log;
    }

    @Test
    public void testImportNeedsAMoveToThisAddress()
    {
        TestUser alice = this.register("alice", this.home);
        alice.client().resolveOwnState();
        List<AccountLogEntry> log = new ArrayList<>(alice.client().getOwnLog());

        AccountState state = AccountState.replay(log.getFirst().address(), log);
        PeerAddress named = randomAddress("alice", this.remote);
        PeerAddress claimed = randomAddress("alice", this.remote);
        log.add(AccountLogEntry.move(state, named, alice.identity().accountKeyPair()));
        IdentityFile identity = alice.identity().movedTo(claimed);
        SessionIdentity session = alice.client().getSessionIdentity();
        assertThrows(SocialboxException.class, () -> this.track(SocialboxClient.builder()
                .identity(identity)
                .session(new SessionIdentity(claimed, session.signingKeyPair(), session.kexKeyPair()))
                .importing(log, List.of(), alice.client().peekKeyRing().getSecrets(), Map.of())
                .challengeHandler(registrationHandler(this.remote))
                .connect()));
    }

    @Test
    public void testImportNeedsTheWholeLog()
    {
        TestUser alice = this.register("alice", this.home);
        alice.client().resolveOwnState();
        List<AccountLogEntry> log = new ArrayList<>(alice.client().getOwnLog());
        AccountState state = AccountState.replay(log.getFirst().address(), log);
        PeerAddress next = randomAddress("alice", this.remote);
        log.add(AccountLogEntry.move(state, next, alice.identity().accountKeyPair()));

        List<AccountLogEntry> headless = log.subList(1, log.size());
        IdentityFile identity = alice.identity().movedTo(next);
        SessionIdentity session = alice.client().getSessionIdentity();
        assertThrows(SocialboxException.class, () -> this.track(SocialboxClient.builder()
                .identity(identity)
                .session(new SessionIdentity(next, session.signingKeyPair(), session.kexKeyPair()))
                .importing(headless, List.of(), alice.client().peekKeyRing().getSecrets(), Map.of())
                .challengeHandler(registrationHandler(this.remote))
                .connect()));
        assertError(StandardError.PEER_NOT_FOUND, () -> this.register("carol", this.remote).client().resolvePeer(next));
    }
}
