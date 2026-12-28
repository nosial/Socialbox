package net.nosial.socialbox.server.integration.hosts;

import net.nosial.socialbox.objects.accounts.InvitationAllowance;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.RecoveryCode;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.SessionInfo;
import net.nosial.socialbox.objects.accounts.Invitation;
import net.nosial.socialbox.objects.accounts.InvitationCreated;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.management.ManagementServerInfo;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class InvitationTest extends SocialboxTestCase
{
    @Test
    public void testOneUse()
    {
        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.TEAPOT));
        InvitationCreated created = keeper.invitations().create();
        assertEquals(1, created.invitation().maxUses());
        assertTrue(created.invitation().expires() > System.currentTimeMillis());

        String typed = created.code().toLowerCase().replaceAll("(.{4})", "$1-") + " ";
        SocialboxClient first = this.pending(randomAddress("first", TestServers.TEAPOT));
        assertTrue(first.verification().answerInvitation(typed));
        SocialboxClient second = this.pending(randomAddress("second", TestServers.TEAPOT));
        assertFalse(second.verification().answerInvitation(created.code()), "a use held by a registration under way was given twice");

        assertTrue(first.completeChallenges(challengeHandler(null, null)).authenticated());
        assertFalse(second.verification().answerInvitation(created.code()));
        assertEquals(1, this.invitation(keeper, created).uses());
    }

    @Test
    public void testParallelRegistrationsNeverPassTheLimit()
    {
        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.TEAPOT));
        InvitationCreated created = keeper.invitations().create(3L, null);
        List<Boolean> admitted = parallel(8, index ->
        {
            SocialboxClient client = this.pending(randomAddress("rush", TestServers.TEAPOT));
            return client.verification().answerInvitation(created.code()) && client.completeChallenges(challengeHandler(null, null)).authenticated();
        });
        assertEquals(3, admitted.stream().filter(Boolean::booleanValue).count());
        assertFalse(this.pending(randomAddress("rush", TestServers.TEAPOT)).verification().answerInvitation(created.code()));
    }

    @Test
    public void testNothingWorksBeforeTheInvitation()
    {
        SocialboxClient client = this.pending(randomAddress("early", TestServers.TEAPOT));
        assertTrue(client.getSessionState().flags().contains(SessionFlag.VER_INVITATION));
        assertError(StandardError.AUTHENTICATION_REQUIRED, () -> client.documents().acceptTermsOfService());
        assertError(StandardError.AUTHENTICATION_REQUIRED, () -> client.settings().addInformationField(InformationFieldName.DISPLAY_NAME, DISPLAY_NAME, null));
        assertError(StandardError.AUTHENTICATION_REQUIRED, () -> client.sync().list(0, null));
        assertTrue(client.ping());

        assertFalse(client.verification().answerInvitation("not a code"));
        assertFalse(client.verification().answerInvitation("A".repeat(26)));
        assertTrue(client.verification().answerInvitation(TestServers.invitationCode(TestServers.TEAPOT)));
        assertTrue(client.documents().acceptTermsOfService());
    }

    @Test
    public void testNobodyHoldsANameWithoutAnInvitation()
    {
        PeerAddress wanted = randomAddress("wanted", TestServers.TEAPOT);
        SocialboxClient squatter = this.pending(wanted);
        SocialboxClient owner = this.track(SocialboxClient.builder().identity(IdentityFile.generate(wanted)).recoveryKey(RecoveryCode.generate().publicKey())
                .challengeHandler(registrationHandler(TestServers.TEAPOT)).connect());
        assertTrue(owner.getSessionState().authenticated());
        assertThrows(SocialboxException.class, () -> squatter.verification().answerInvitation(TestServers.invitationCode(TestServers.TEAPOT)));

        PeerAddress held = randomAddress("held", TestServers.TEAPOT);
        assertTrue(this.pending(held).verification().answerInvitation(TestServers.invitationCode(TestServers.TEAPOT)));
        assertRefused(StandardError.NAME_TAKEN, () -> this.pending(held));
        assertRefused(StandardError.NAME_TAKEN, () -> this.pending(new PeerAddress(TestServers.ADMINISTRATOR, TestServers.TEAPOT)));
    }

    @Test
    public void testCodesEnd() throws InterruptedException
    {
        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.TEAPOT));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> keeper.invitations().create(1L, System.currentTimeMillis() - 1_000));
        long expires = System.currentTimeMillis() + 1_000;
        String expired = keeper.invitations().create(1L, expires).code();
        InvitationCreated deleted = keeper.invitations().create(0L, 0L);
        assertTrue(keeper.invitations().delete(deleted.invitation().invitationUuid()));
        assertFalse(keeper.invitations().delete(deleted.invitation().invitationUuid()));
        waitUntil(expires);

        SocialboxClient late = this.pending(randomAddress("late", TestServers.TEAPOT));
        assertFalse(late.verification().answerInvitation(expired));
        assertFalse(late.verification().answerInvitation(deleted.code()));
    }

    @Test
    public void testDeletingAnInvitationEndsRegistrationsUnderWay()
    {
        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.TEAPOT));
        InvitationCreated created = keeper.invitations().create();
        SocialboxClient client = this.pending(randomAddress("revoked", TestServers.TEAPOT));
        assertTrue(client.verification().answerInvitation(created.code()));
        keeper.invitations().delete(created.invitation().invitationUuid());

        SessionInfo state = client.completeChallenges(challenge -> challenge.flag() == SessionFlag.VER_INVITATION ?
                TestServers.invitationCode(TestServers.TEAPOT) : challengeHandler(null, null).answer(challenge));
        assertTrue(state.authenticated());
    }

    @Test
    public void testWhoInvites()
    {
        assertError(StandardError.FEATURE_DISABLED, () -> this.register("open", TestServers.COFFEE).client().invitations().create());
        assertError(StandardError.FORBIDDEN, () -> this.register("member", TestServers.TEAPOT).client().invitations().create());

        SocialboxClient operator = this.track(TestServers.operator(TestServers.TEAPOT));
        assertFalse(operator.invitations().create().code().isBlank());
        ManagementServerInfo teapot = operator.management().getServer();
        assertFalse(teapot.registration());
        assertEquals("administrators", teapot.invitations());

        TestUser member = this.register("member", TestServers.SUGAR);
        assertError(StandardError.LIMIT_EXCEEDED, () -> member.client().invitations().create(0L, null));
        InvitationCreated created = member.client().invitations().create();
        for(int i = 1; i < 10; i++)
        {
            member.client().invitations().create();
        }

        assertError(StandardError.LIMIT_EXCEEDED, () -> member.client().invitations().create());
        assertEquals(10, member.client().invitations().list().size());
        TestUser other = this.register("other", TestServers.SUGAR);
        assertTrue(other.client().invitations().list().isEmpty());
        assertFalse(other.client().invitations().delete(created.invitation().invitationUuid()), "an account deleted another's invitation");

        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.SUGAR));
        assertTrue(keeper.management().setAccountStatus(member.address(), StandingStatus.DISABLED));
        assertFalse(this.pending(randomAddress("friend", TestServers.SUGAR)).verification().answerInvitation(created.code()));
    }

    @Test
    public void testUsedInvitationsKeepCounting()
    {
        TestUser member = this.register("member", TestServers.SUGAR);
        InvitationAllowance fresh = member.client().invitations().getAllowance();
        assertTrue(fresh.allowed());
        assertEquals(20, fresh.remaining());
        InvitationCreated created = member.client().invitations().create(2L, null);
        assertEquals(18, member.client().invitations().getAllowance().remaining());
        SocialboxClient friend = this.pending(randomAddress("friend", TestServers.SUGAR));
        assertTrue(friend.verification().answerInvitation(created.code()));
        assertTrue(friend.completeChallenges(challengeHandler(null, null)).authenticated());

        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.SUGAR));
        assertEquals(member.address(), keeper.management().listInvitations(1).items().stream()
                .filter(entry -> entry.invitation().invitationUuid().equals(created.invitation().invitationUuid())).findFirst().orElseThrow().creator());
        assertTrue(keeper.management().deleteInvitation(created.invitation().invitationUuid()));
        assertFalse(keeper.management().deleteInvitation(created.invitation().invitationUuid()));
        InvitationAllowance after = member.client().invitations().getAllowance();
        assertEquals(19, after.remaining(), "the unused place comes back and the used one does not");
        assertTrue(after.resets() > System.currentTimeMillis());
        assertEquals(1, keeper.management().getAccount(member.address()).admitted());

        member.client().invitations().create(10L, null);
        member.client().invitations().create(9L, null);
        assertError(StandardError.LIMIT_EXCEEDED, () -> member.client().invitations().create());
        assertFalse(member.client().invitations().getAllowance().allowed());
        assertNull(keeper.invitations().getAllowance().remaining());
        assertFalse(this.register("member", TestServers.TEAPOT).client().invitations().getAllowance().allowed());
    }

    @Test
    public void testMovingInNeedsAnInvitation()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        alice.client().resolveOwnState();
        assertError(StandardError.AUTHENTICATION_REQUIRED, () -> this.track(alice.client().moving().moveTo(alice.identity(),
                randomAddress("alice", TestServers.TEAPOT), challengeHandler(null, null))));

        TestUser john = this.register("john", TestServers.COFFEE);
        john.client().resolveOwnState();
        PeerAddress next = randomAddress("john", TestServers.TEAPOT);
        SocialboxClient moved = this.track(john.client().moving().moveTo(john.identity(), next, registrationHandler(TestServers.TEAPOT)));
        assertEquals(next, moved.resolveOwnState().getAddress());
    }

    private SocialboxClient pending(PeerAddress address)
    {
        return this.signIn(IdentityFile.generate(address));
    }

    private Invitation invitation(SocialboxClient creator, InvitationCreated created)
    {
        return creator.invitations().list().stream().filter(invitation -> invitation.invitationUuid().equals(created.invitation().invitationUuid()))
                .findFirst().orElseThrow();
    }
}
