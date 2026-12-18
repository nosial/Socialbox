package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AccountsLogTest extends SocialboxTestCase
{
    @Test
    public void testAppendAndPage()
    {
        TestUser user = this.register("log", this.home);
        AccountState before = user.client().resolveAccountState(user.address());
        AccountLogHead head = user.client().settings().appendAccountLog(List.of(user.identity().addSession(before,
                SessionIdentity.generate(user.address()))));
        assertEquals(before.getSeq() + 1, head.seq());

        List<AccountLogEntry> all = user.client().getAccountLog(user.address(), -1);
        assertEquals(head.seq(), all.getLast().seq());
        for(int i = 1; i < all.size(); i++)
        {
            assertEquals(all.get(i - 1).seq() + 1, all.get(i).seq(), "the log has a gap or is out of order");
        }

        assertEquals(1, user.client().getAccountLog(user.address(), head.seq() - 1).size());
        assertTrue(user.client().getAccountLog(user.address(), head.seq()).isEmpty());
        assertTrue(user.client().getAccountLog(user.address(), Long.MAX_VALUE).isEmpty());

        TestUser stranger = this.register("reader", this.remote);
        SocialboxClient anonymous = this.anonymous(this.home, TransportType.HTTP);
        List<Long> seqs = all.stream().map(AccountLogEntry::seq).toList();
        assertEquals(seqs, stranger.client().getAccountLog(user.address(), -1).stream().map(AccountLogEntry::seq).toList());
        assertEquals(seqs, anonymous.getAccountLog(user.address(), -1).stream().map(AccountLogEntry::seq).toList());
        assertArrayEquals(head.hash(), anonymous.resolveAccountState(user.address()).getHead().hash());
        assertArrayEquals(head.hash(), stranger.client().resolveAccountState(user.address()).getHead().hash());
        assertEquals(user.address(), user.client().getSelf().address());
    }

    @Test
    public void testReplayedAndStaleEntries()
    {
        TestUser user = this.register("replay", this.remote);
        AccountState state = user.client().resolveAccountState(user.address());
        AccountLogEntry first = user.identity().addSession(state, SessionIdentity.generate(user.address()));
        AccountLogEntry stale = user.identity().addSession(state, SessionIdentity.generate(user.address()));
        AccountLogHead head = user.client().settings().appendAccountLog(List.of(first));

        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> user.client().settings().appendAccountLog(List.of(first)));
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> user.client().settings().appendAccountLog(List.of(stale)));
        user.client().invalidateOwnState();
        assertEquals(head.seq(), user.client().resolveAccountState(user.address()).getSeq());
        assertEquals(state.countActiveSessions() + 1, user.client().resolveAccountState(user.address()).countActiveSessions());
    }

    @Test
    public void testBatchMustChain()
    {
        TestUser user = this.register("chain", this.third);
        AccountState state = user.client().resolveAccountState(user.address());
        AccountLogEntry one = user.identity().addSession(state, SessionIdentity.generate(user.address()));
        AccountLogEntry two = user.identity().addSession(state, SessionIdentity.generate(user.address()));
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> user.client().settings().appendAccountLog(List.of(one, two)));
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> user.client().settings().appendAccountLog(List.of(two, one)));
        user.client().invalidateOwnState();
        assertEquals(state.getSeq(), user.client().resolveAccountState(user.address()).getSeq());

        AccountLogEntry chained = user.identity().addSession(state.apply(one), SessionIdentity.generate(user.address()));
        assertEquals(state.getSeq() + 2, user.client().settings().appendAccountLog(List.of(one, chained)).seq());
    }

    @Test
    public void testOnlyOwnKeysWrite()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        AccountState aliceState = alice.client().resolveAccountState(alice.address());
        AccountState bobState = bob.client().resolveAccountState(bob.address());

        AccountLogEntry bobsEntry = bob.identity().addSession(bobState, SessionIdentity.generate(bob.address()));
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> alice.client().settings().appendAccountLog(List.of(bobsEntry)));

        IdentityFile forger = IdentityFile.generate(alice.address());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> alice.client().settings().appendAccountLog(List.of(
                forger.addSession(aliceState, SessionIdentity.generate(alice.address())))));

        alice.client().invalidateOwnState();
        bob.client().invalidateOwnState();
        assertEquals(aliceState.getSeq(), alice.client().resolveAccountState(alice.address()).getSeq());
        assertEquals(bobState.getSeq(), bob.client().resolveAccountState(bob.address()).getSeq());
    }

    @Test
    public void testEmptyAndOddInputs()
    {
        TestUser user = this.register("odd", this.fourth);
        AccountState state = user.client().resolveAccountState(user.address());
        assertCleanAnswer("an empty append", () -> user.client().settings().appendAccountLog(List.of()));
        assertCleanAnswer("a negative cursor", () -> user.client().getAccountLog(user.address(), Long.MIN_VALUE));
        user.client().invalidateOwnState();
        assertEquals(state.getSeq(), user.client().resolveAccountState(user.address()).getSeq());
        assertEquals(state.getSeq(), user.client().getAccountLog(user.address(), -1).getLast().seq());
    }
}
