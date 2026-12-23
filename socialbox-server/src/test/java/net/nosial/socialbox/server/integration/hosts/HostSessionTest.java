package net.nosial.socialbox.server.integration.hosts;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.methods.BotsMethods;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.accounts.InvitationCreated;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotCommand;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.bots.BotKey;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class HostSessionTest extends SocialboxTestCase
{
    @Test
    public void testOnlyTheHostKeyOperates()
    {
        SocialboxClient operator = this.track(TestServers.operator(this.home));
        assertTrue(operator.getSessionState().authenticated());
        assertEquals(!this.home.equals(TestServers.MILK), operator.management().isAvailable());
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

    @Test
    public void testTheOperatorSeesItselfAsOthersDo()
    {
        SocialboxClient operator = this.track(TestServers.operator(this.home));
        PeerAddress host = PeerAddress.host(this.home);
        Peer seen = this.anonymous(this.home, TransportType.HTTP).resolvePeer(host);
        assertNotNull(seen.accountKey());
        assertEquals(seen, operator.getSelf());
        assertEquals(seen, operator.links().resolve(host.toString()).peer());
        assertEquals(seen, this.register("visitor", this.home).client().links().resolve(host.toString()).peer());
    }

    @Test
    public void testTheOperatorManagesBotsOfTheServer()
    {
        SocialboxClient operator = this.track(TestServers.operator(TestServers.COFFEE));
        BotCreated created = operator.bots().create(uniqueName("house") + "bot", "House");
        PeerAddress bot = created.bot().address();
        try
        {
            assertTrue(operator.bots().list().stream().anyMatch(info -> info.address().equals(bot)));
            assertEquals(List.of(BotFeature.INBOX), operator.bots().update(bot, List.of(BotFeature.INBOX)).enabled());
            assertEquals(1, operator.bots().setCommands(bot, List.of(new BotCommand("help", "Shows help"))).commands().size());
            assertEquals(bot, this.track(SocialboxClient.builder().bot(created.key()).connect()).getSelf().address());

            BotKey second = operator.bots().issueKey(bot);
            assertEquals(2, operator.bots().get(bot).keys().size());
            assertTrue(operator.bots().revokeKey(bot, BotsMethods.identity(second).signingKeyPair().publicKey()));
            assertEquals(1, operator.bots().get(bot).keys().size());

            SocialboxClient alice = this.register("alice", TestServers.COFFEE).client();
            assertTrue(alice.bots().list().isEmpty());
            assertError(StandardError.NOT_FOUND, () -> alice.bots().get(bot));
            assertError(StandardError.NOT_FOUND, () -> alice.bots().setCommands(bot, List.of()));
            assertError(StandardError.NOT_FOUND, () -> alice.bots().delete(bot));
            PeerAddress hers = alice.bots().create(uniqueName("hers") + "bot", null).bot().address();
            assertError(StandardError.NOT_FOUND, () -> operator.bots().issueKey(hers));
            assertError(StandardError.NOT_FOUND, () -> operator.bots().setCommands(hers, List.of()));
            assertError(StandardError.NOT_FOUND, () -> operator.bots().delete(hers));
        }
        finally
        {
            assertTrue(operator.bots().delete(bot));
        }
    }
}
