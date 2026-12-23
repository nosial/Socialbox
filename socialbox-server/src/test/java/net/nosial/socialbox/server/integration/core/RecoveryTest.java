package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.methods.MovingMethods;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RecoveryTest extends SocialboxTestCase
{
    private static final String NOTES = "test.notes";
    private static final byte[] DIARY = "dear diary".getBytes(StandardCharsets.UTF_8);

    @Test
    public void testOwnerTakesTheAccountBackFromAThief()
    {
        TestUser alice = this.register("alice", this.home);
        alice.client().sync().put(NOTES, "diary", DIARY);
        String code = alice.client().moving().setRecoveryKey(alice.identity());
        long fork = alice.client().resolveOwnState().getSeq() + 1;

        SocialboxClient thief = this.signIn(alice.identity());
        TypedKey thiefKey = thief.getIdentityKeyPair().publicKey();
        IdentityFile stolen = thief.rotateAccountKey(alice.identity());
        thief.revokeSession(stolen, alice.client().getIdentityKeyPair().publicKey());

        MovingMethods.Recovered recovered = alice.client().moving().recover(code, alice.identity(), fork, List.of(thiefKey), challengeHandler(null, null));
        SocialboxClient owner = this.track(recovered.client());
        AccountState state = owner.resolveOwnState();
        assertEquals(alice.address(), state.getAddress());
        assertEquals(recovered.identity().accountKeyPair().publicKey(), state.getAccountKey());
        assertNotEquals(SessionStatus.ACTIVE, state.getSessionStatus(thiefKey));
        assertEquals(SessionStatus.ACTIVE, state.getSessionStatus(alice.client().getIdentityKeyPair().publicKey()));
        assertArrayEquals(DIARY, owner.sync().get(NOTES, "diary"));

        assertThrows(SocialboxException.class, () -> this.signIn(stolen));
        assertThrows(SocialboxException.class, () -> this.signIn(alice.identity()));
        assertThrows(SocialboxException.class, thief::getSessionState);
        this.signIn(recovered.identity());

        assertThrows(RuntimeException.class, () -> owner.moving().recover(code, recovered.identity(), fork, List.of(), challengeHandler(null, null)));
        assertEquals(recovered.identity().accountKeyPair().publicKey(), owner.resolveOwnState().getAccountKey());
        assertTrue(owner.ping());
    }

    @Test
    public void testRecoveryRepairsWhatTheThiefWrote()
    {
        TestUser alice = this.register("alice", this.home);
        alice.client().sync().put(NOTES, "diary", DIARY);
        alice.client().sync().put(NOTES, "letter", DIARY);
        alice.client().sync().put(NOTES, "untouched", DIARY);
        alice.client().sync().pull();
        String code = alice.client().moving().setRecoveryKey(alice.identity());
        long fork = alice.client().resolveOwnState().getSeq() + 1;

        SocialboxClient thief = this.signIn(alice.identity());
        TypedKey thiefKey = thief.getIdentityKeyPair().publicKey();
        IdentityFile stolen = thief.rotateAccountKey(alice.identity());
        thief.revokeSession(stolen, alice.client().getIdentityKeyPair().publicKey());
        thief.sync().put(NOTES, "diary", new byte[]{1});
        thief.sync().delete(NOTES, "letter");
        thief.sync().put(NOTES, "planted", new byte[]{2});
        thief.sync().put("test.planted", "planted", new byte[]{3});

        SocialboxClient owner = this.track(alice.client().moving().recover(code, alice.identity(), fork, List.of(thiefKey), challengeHandler(null, null)).client());
        assertArrayEquals(DIARY, owner.sync().get(NOTES, "diary"));
        assertArrayEquals(DIARY, owner.sync().get(NOTES, "letter"));
        assertArrayEquals(DIARY, owner.sync().get(NOTES, "untouched"));
        assertEquals(3, owner.sync().getAll(NOTES).size());
        assertTrue(owner.sync().getAll("test.planted").isEmpty());
        owner.sync().put(NOTES, "after", DIARY);
        assertEquals(4, owner.sync().getAll(NOTES).size());
    }

    @Test
    public void testRecoveryCodeUndoesAMove()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.third);
        alice.client().sync().put(NOTES, "diary", DIARY);
        String code = alice.client().moving().setRecoveryKey(alice.identity());
        long fork = alice.client().resolveOwnState().getSeq() + 1;
        bob.client().contacts().pin(bob.client().contacts().resolve(alice.address()));

        PeerAddress next = randomAddress("alice", this.remote);
        SocialboxClient moved = this.track(alice.client().moving().moveTo(alice.identity(), next, registrationHandler(next.domain())));
        moved.settings().setDiscoverable(true);
        moved.resolveOwnState();
        assertEquals(next, bob.client().contacts().followMove(moved.getOwnLog()).address());

        MovingMethods.Recovered recovered = moved.moving().recover(code, alice.identity(), fork, List.of(), challengeHandler(null, null));
        SocialboxClient back = this.track(recovered.client());
        assertEquals(alice.address(), back.resolveOwnState().getAddress());
        assertArrayEquals(DIARY, back.sync().get(NOTES, "diary"));
        assertEquals(alice.address(), bob.client().contacts().followMove(back.getOwnLog()).address());

        SocialboxClient anyone = this.anonymous(this.remote, TransportType.TCP);
        assertEquals(alice.address(), eventually(() -> anyone.resolvePeer(next).movedTo(), alice.address()::equals));
        assertThrows(SocialboxException.class, () -> this.signIn(alice.identity().movedTo(next)));
        assertThrows(SocialboxException.class, moved::getSessionState);
    }

    @Test
    public void testContactsStillFindAHiddenAccountAfterRecovery()
    {
        TestUser alice = this.registerHidden("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        String code = alice.client().moving().setRecoveryKey(alice.identity());
        long fork = alice.client().resolveOwnState().getSeq() + 1;
        SocialboxClient thief = this.signIn(alice.identity());
        thief.rotateAccountKey(alice.identity());

        // Bob saw the log as the thief left it, which the recovery replaces
        AccountState seen = bob.client().contacts().resolve(alice.address(), true, alice.client().getIdentityKeyPair().publicKey());
        bob.client().contacts().pin(seen);
        assertTrue(seen.getSeq() >= fork);
        this.track(alice.client().moving().recover(code, alice.identity(), fork, List.of(thief.getIdentityKeyPair().publicKey()), challengeHandler(null, null)).client());

        assertArrayEquals(seen.getAccountId(), bob.client().contacts().resolve(alice.address(), true).getAccountId());
        assertFalse(bob.client().contacts().isDeleted(alice.address()));
        assertFalse(bob.client().contacts().get(alice.address()).isGone());
        TestUser stranger = this.register("stranger", this.remote);
        assertError(StandardError.PEER_NOT_FOUND, () -> stranger.client().contacts().resolve(alice.address()));
    }

    @Test
    @Servers(home = FunctionSet.MANAGEMENT)
    public void testDisabledAccountsAreGoneForStrangersOnly()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser stranger = this.register("stranger", this.remote);
        bob.client().contacts().remember(alice.address());
        SocialboxClient operator = this.track(TestServers.manager(this.home));
        assertTrue(operator.management().setAccountStatus(alice.address(), StandingStatus.DISABLED));

        assertEquals(alice.address(), bob.client().contacts().resolve(alice.address(), true).getAddress());
        assertFalse(bob.client().contacts().get(alice.address()).isGone());
        assertError(StandardError.PEER_NOT_FOUND, () -> bob.client().resolvePeer(alice.address()));
        assertError(StandardError.PEER_NOT_FOUND, () -> stranger.client().contacts().resolve(alice.address()));
        assertEquals(StandingStatus.NOT_FOUND, stranger.client().originOf(this.home).getStanding(alice.address(), null, null, null).status());
        assertThrows(SocialboxException.class, () -> this.signIn(alice.identity()));
    }

    @Test
    @Servers(FunctionSet.INBOX)
    public void testOldCodeUndoesAReplacedRecoveryKeyAndMove()
    {
        TestUser alice = this.register("alice", this.home);
        String code = alice.client().moving().setRecoveryKey(alice.identity());
        SocialboxClient thief = this.signIn(alice.identity());
        String stolenCode = thief.moving().setRecoveryKey(alice.identity());
        this.awaitNotification(alice, NotificationCategory.ACCOUNT_RECOVERY.getName());

        PeerAddress next = randomAddress("alice", this.remote);
        this.track(thief.moving().moveTo(alice.identity(), next, registrationHandler(next.domain())));

        // The owner's device was signed out and still finds what happened
        List<AccountLogEntry> undoable = alice.client().moving().undoable();
        assertEquals(List.of(AccountLogEntryType.RECOVERY_KEY_SET, AccountLogEntryType.MOVE), undoable.stream().map(AccountLogEntry::type).toList());
        long fork = undoable.getFirst().seq();
        MovingMethods.Recovered recovered = alice.client().moving().recover(code, alice.identity(), fork, List.of(thief.getIdentityKeyPair().publicKey()),
                challengeHandler(null, null));
        SocialboxClient owner = this.track(recovered.client());
        assertEquals(alice.address(), owner.resolveOwnState().getAddress());
        assertThrows(RuntimeException.class, () -> owner.moving().recover(stolenCode, recovered.identity(), fork, List.of(), challengeHandler(null, null)));
        assertEquals(recovered.identity().accountKeyPair().publicKey(), owner.resolveOwnState().getAccountKey());
    }

    @Test
    public void testRecoveryAtAnotherServerEndsTheStolenAccount()
    {
        TestUser alice = this.register("alice", this.home);
        String code = alice.client().moving().setRecoveryKey(alice.identity());
        long fork = alice.client().resolveOwnState().getSeq() + 1;
        SocialboxClient thief = this.signIn(alice.identity());
        IdentityFile stolen = thief.rotateAccountKey(alice.identity());

        PeerAddress next = randomAddress("alice", this.remote);
        MovingMethods.Recovered recovered = alice.client().moving().recover(code, alice.identity(), next, fork,
                List.of(thief.getIdentityKeyPair().publicKey()), registrationHandler(this.remote));
        assertEquals(next, this.track(recovered.client()).resolveOwnState().getAddress());

        SocialboxClient anyone = this.anonymous(this.home, TransportType.TCP);
        assertEquals(next, eventually(() -> anyone.resolvePeer(alice.address()).movedTo(), next::equals));
        assertThrows(SocialboxException.class, () -> this.signIn(stolen));
    }

    @Test
    public void testOnlyTheAccountsOwnCodeRecoversIt()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser mallory = this.register("mallory", this.home);
        alice.client().moving().setRecoveryKey(alice.identity());
        String foreign = mallory.client().moving().setRecoveryKey(mallory.identity());
        AccountState before = alice.client().resolveOwnState();
        assertError(StandardError.FORBIDDEN, () -> alice.client().moving().recover(foreign, alice.identity(), -1, List.of(), challengeHandler(null, null)));
        assertEquals(before.getAccountKey(), alice.client().resolveOwnState().getAccountKey());
    }
}
