package net.nosial.socialbox.server.integration.hosts;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.accounts.InvitationCreated;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class HostSessionTest extends SocialboxTestCase
{
    @Test
    public void testOnlyTheHostKeyOperates()
    {
        SocialboxClient operator = this.track(TestServers.operator(this.home));
        assertTrue(operator.getSessionState().authenticated());
        assertTrue(operator.management().isAvailable());
        assertRefused(StandardError.FORBIDDEN, () -> SocialboxClient.builder().host(this.home, SigningKeyPair.generate()).connect());
    }

    @Test
    public void testTheOperatorHasNoAccount()
    {
        SocialboxClient operator = this.track(TestServers.operator(this.home));
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> operator.sync().list(0, null));
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> operator.files().list(1, 10));
    }

    @Test
    public void testNothingOfOtherServersIsOpenToTheOperator()
    {
        SocialboxClient operator = this.track(TestServers.operator(TestServers.COFFEE));
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> operator.host().inboxDeliver(List.of()));
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> operator.host().chatsDeliver(List.of()));
    }

    @Test
    public void testTheOperatorInvites()
    {
        SocialboxClient operator = this.track(TestServers.operator(TestServers.TEAPOT));
        InvitationCreated created = operator.invitations().create();
        assertTrue(operator.invitations().list().contains(created.invitation()));
        PeerAddress address = randomAddress("invited", TestServers.TEAPOT);
        SocialboxClient invited = this.signIn(IdentityFile.generate(address));
        assertTrue(invited.verification().answerInvitation(created.code()));
        assertTrue(operator.invitations().delete(created.invitation().invitationUuid()));

        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.TEAPOT));
        InvitationCreated kept = keeper.invitations().create();
        assertFalse(operator.invitations().list().contains(kept.invitation()));
        assertFalse(operator.invitations().delete(kept.invitation().invitationUuid()));
        assertTrue(keeper.invitations().delete(kept.invitation().invitationUuid()));
        assertEquals(PeerAddress.host(TestServers.TEAPOT), operator.getAddress());
    }
}
