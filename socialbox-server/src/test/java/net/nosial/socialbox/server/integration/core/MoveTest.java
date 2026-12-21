package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
        assertThrows(SocialboxException.class, () -> this.track(SocialboxClient.builder().identity(squatter)
                .challengeHandler(registrationHandler(this.home)).connect()));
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
                .importing(log, alice.client().peekKeyRing().getSecrets(), Map.of())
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
                .importing(headless, alice.client().peekKeyRing().getSecrets(), Map.of())
                .challengeHandler(registrationHandler(this.remote))
                .connect()));
        assertError(StandardError.PEER_NOT_FOUND, () -> this.register("carol", this.remote).client().resolvePeer(next));
    }
}
