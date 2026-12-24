package net.nosial.socialbox.server.integration.core;

import java.util.ArrayList;
import java.util.Map;
import java.util.function.Function;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.client.objects.RecoveryCode;
import net.nosial.socialbox.classes.cryptography.Transparency;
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
        String code = alice.recoveryCode();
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
    public void testRecoveryRemovesAPasswordNobodyCanAnswerFor()
    {
        TestUser alice = this.register("alice", this.home);
        String code = alice.recoveryCode();
        assertTrue(alice.client().settings().setPassword("correct horse"));
        SocialboxClient waiting = this.signIn(alice.identity());
        assertError(StandardError.FORBIDDEN, () -> waiting.settings().deletePassword(alice.identity().accountKeyPair()));
        assertFalse(waiting.getSessionState().authenticated());

        MovingMethods.Recovered recovered = alice.client().moving().recover(code, alice.identity(), -1, List.of(), challengeHandler(null, null));
        SocialboxClient owner = this.track(recovered.client());
        assertTrue(owner.getSessionState().authenticated());
        assertTrue(owner.settings().setPassword("battery staple"));
        assertTrue(this.signIn(recovered.identity()).verification().passwordAuthentication("battery staple"));
    }

    @Test
    public void testRecoveryRepairsWhatTheThiefWrote()
    {
        TestUser alice = this.register("alice", this.home);
        alice.client().sync().put(NOTES, "diary", DIARY);
        alice.client().sync().put(NOTES, "letter", DIARY);
        alice.client().sync().put(NOTES, "untouched", DIARY);
        alice.client().sync().pull();
        String code = alice.recoveryCode();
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
        String code = alice.recoveryCode();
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
        String code = alice.recoveryCode();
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
        assertEquals(StandingStatus.NOT_FOUND, stranger.client().originOf(this.home).getStanding(alice.address(), null, null, null, null).status());
        assertThrows(SocialboxException.class, () -> this.signIn(alice.identity()));
    }

    @Test
    @Servers(FunctionSet.INBOX)
    public void testOldCodeUndoesAReplacedRecoveryKeyAndMove()
    {
        TestUser alice = this.register("alice", this.home);
        String code = alice.recoveryCode();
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
        String code = alice.recoveryCode();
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
        String foreign = mallory.recoveryCode();
        AccountState before = alice.client().resolveOwnState();
        assertError(StandardError.FORBIDDEN, () -> alice.client().moving().recover(foreign, alice.identity(), -1, List.of(), challengeHandler(null, null)));
        assertEquals(before.getAccountKey(), alice.client().resolveOwnState().getAccountKey());
    }

    @Test
    public void testRegisteringNeedsARecoveryKey()
    {
        IdentityFile identity = IdentityFile.generate(randomAddress("alice", this.home));
        assertError(StandardError.UNSUPPORTED_CHALLENGE, () -> this.track(SocialboxClient.builder().identity(identity).challengeHandler(registrationHandler(this.home)).connect()));

        // A client that leaves it out on purpose fails at the server
        PeerAddress next = randomAddress("alice", this.remote);
        SessionIdentity session = SessionIdentity.generate(next);
        AccountLogEntry genesis = identity.genesis();
        List<AccountLogEntry> log = List.of(genesis, identity.addSession(AccountState.replay(identity.address(), List.of(genesis)), session));
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> this.track(SocialboxClient.builder().identity(identity.movedTo(next)).session(session)
                .importing(log, List.of(), List.of(), Map.of()).challengeHandler(registrationHandler(this.remote)).connect()));
    }

    @Test
    @Servers(FunctionSet.INBOX)
    public void testUsingTheCodeWarnsTheOwner()
    {
        TestUser alice = this.register("alice", this.home);
        MovingMethods.Recovered recovered = alice.client().moving().recover(alice.recoveryCode(), alice.identity(), -1, List.of(), challengeHandler(null, null));
        TestUser owner = new TestUser(recovered.identity(), this.track(recovered.client()), alice.recoveryCode());
        assertEquals(0, this.awaitNotification(owner, NotificationCategory.ACCOUNT_RECOVERY.getName()).content().details().until());

        String next = owner.client().moving().replaceRecoveryKey(alice.recoveryCode());
        owner.client().invalidateOwnState();
        AccountState state = owner.client().resolveOwnState();
        assertEquals(RecoveryCode.parse(next).publicKey(), state.getRecoveryKey());
        assertTrue(state.getMarks().getLast().recovery(), "the old code makes the change final");
    }

    /**
     * A thief dates its entries back by a month, so the server it moves the account to counts the window as over. Only
     * the receipt of the home server shows that the owner was in time.
     */
    @Test
    public void testAReceiptLetsARecoveryInAtTheThiefsServer()
    {
        long past = System.currentTimeMillis() - 2 * ProtocolConstant.OVERRIDE_WINDOW.getValue();
        PeerAddress origin = randomAddress("alice", this.fourth);
        PeerAddress address = randomAddress("alice", this.home);
        PeerAddress stolenTo = randomAddress("alice", this.remote);
        PeerAddress next = randomAddress("alice", this.third);
        IdentityFile identity = IdentityFile.generate(origin);
        SigningKeyPair account = identity.accountKeyPair();
        SigningKeyPair recovery = SigningKeyPair.generate();
        SessionIdentity session = SessionIdentity.generate(address);

        List<AccountLogEntry> log = new ArrayList<>(List.of(dated(identity.genesis(), past, account)));
        extend(log, past, account, state -> AccountLogEntry.create(state, origin, AccountLogEntryType.RECOVERY_KEY_SET, recovery.publicKey(), null, null, account));
        SyncCryptography.Secrets secrets = SyncCryptography.Secrets.generate();
        extend(log, past, account, state -> identity.addSession(state, session));
        extend(log, past, account, state -> SyncCryptography.generationEntry(state, origin, origin, secrets, List.of(session.signingKeyPair().publicKey()), 0, account));
        extend(log, past, account, state -> AccountLogEntry.move(state, address, account));
        this.arrive(identity, session, address, log, secrets);

        List<AccountLogEntry> stolen = new ArrayList<>(log);
        extend(stolen, past, account, state -> AccountLogEntry.create(state, address, AccountLogEntryType.RECOVERY_KEY_SET, SigningKeyPair.generate().publicKey(), null, null, account));
        extend(stolen, past, account, state -> AccountLogEntry.move(state, stolenTo, account));
        this.arrive(identity, session, stolenTo, stolen, secrets);
        SocialboxClient home = this.anonymous(this.home, TransportType.TCP);
        assertEquals(stolenTo, eventually(() -> home.resolvePeer(address).movedTo(), stolenTo::equals));

        IdentityFile fresh = IdentityFile.generate(address);
        List<AccountLogEntry> whole = new ArrayList<>(log);
        long now = System.currentTimeMillis();
        extend(whole, now, recovery, state -> AccountLogEntry.create(state, address, AccountLogEntryType.ACCOUNT_KEY_ROTATE, fresh.accountKeyPair().publicKey(),
                fresh.accountKexKeyPair().publicKey(), null, recovery));
        extend(whole, now, recovery, state -> AccountLogEntry.move(state, next, recovery));
        List<AccountLogEntry> branch = whole.subList(log.size(), whole.size());
        SocialboxClient thiefs = this.anonymous(this.remote, TransportType.TCP);
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> thiefs.settings().appendAccountLog(stolenTo, branch, List.of(), null, List.of()));

        home.settings().appendAccountLog(address, branch, List.of(), null, List.of());
        List<TransparencyProof> receipts = home.getReceipts(address, null, new AccountLogHead(log.getLast().seq(), log.getLast().hash()), null);
        AccountState state = AccountState.replay(origin, whole);
        assertEquals(1, receipts.size());
        assertTrue(Transparency.verifyReceipt(receipts.getFirst(), state, log.size(), System.currentTimeMillis() + ProtocolConstant.MAX_CLOCK_SKEW.getValue()));

        // The home server hands the branch and its receipt over by itself
        assertEquals(next, eventually(() -> thiefs.resolvePeer(stolenTo).movedTo(), next::equals));
    }

    private void arrive(IdentityFile identity, SessionIdentity session, PeerAddress address, List<AccountLogEntry> log, SyncCryptography.Secrets secrets)
    {
        SocialboxClient client = this.track(SocialboxClient.builder().identity(identity.movedTo(address))
                .session(new SessionIdentity(address, session.signingKeyPair(), session.kexKeyPair()))
                .importing(log, List.of(), List.of(secrets.root()), Map.of()).challengeHandler(registrationHandler(address.domain())).connect());
        client.settings().setDiscoverable(true);
    }

    private static void extend(List<AccountLogEntry> log, long time, SigningKeyPair signer, Function<AccountState, AccountLogEntry> next)
    {
        log.add(dated(next.apply(AccountState.replay(log.getFirst().address(), log)), time, signer));
    }

    private static AccountLogEntry dated(AccountLogEntry entry, long time, SigningKeyPair signer)
    {
        return signed(entry, time, signer.sign(signed(entry, time, new byte[0]).tbs()));
    }

    private static AccountLogEntry signed(AccountLogEntry entry, long time, byte[] signature)
    {
        return new AccountLogEntry(entry.address(), entry.seq(), entry.prev(), entry.type(), entry.key(), entry.kexKey(), entry.members(), entry.blocksHead(),
                entry.revocationsHead(), entry.chainFrom(), entry.rootCheck(), entry.compromised(), entry.spaceHeads(), time, entry.signer(), signature);
    }
}
