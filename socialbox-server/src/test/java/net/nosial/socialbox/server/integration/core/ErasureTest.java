package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.contacts.GrantCheck;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.enums.contacts.GrantStatus;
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

public class ErasureTest extends SocialboxTestCase
{
    @Test
    public void testNewSessionCannotErase()
    {
        TestUser user = this.register("erase", this.home);
        assertError(StandardError.FORBIDDEN, () -> user.client().settings().eraseAccount(null, null));
        assertEquals(0, user.client().settings().getErase());
    }

    @Test
    public void testDeletedAccountLeavesNoIdentity()
    {
        TestUser alice = this.register("alice", TestServers.TEAPOT);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        TestUser host = this.register("host", TestServers.SUGAR);
        ChatAddress lounge = host.client().chats().create(uniqueName("lounge"), ChatSettings.group("Lounge", null)).chat();
        alice.client().chats().join(lounge);
        assertTrue(alice.client().forDomain(TestServers.MILK).ping());
        bob.client().contacts().remember(alice.address());
        TrustGrant grant = bob.client().contacts().grant(alice.address(), List.of(), 0);

        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.TEAPOT));
        keeper.management().deleteAccount(alice.address());
        IdentityFile identity = IdentityFile.generate(alice.address());
        SocialboxClient newcomer = this.track(SocialboxClient.builder().identity(identity).transport(TransportType.TCP)
                .challengeHandler(registrationHandler(TestServers.TEAPOT)).connect());
        newcomer.settings().setDiscoverable(true);

        assertTrue(newcomer.forDomain(TestServers.SUGAR).ping());
        BoardAddress board = new BoardAddress(uniqueName("again"), TestServers.MILK);
        assertEquals(alice.address(), newcomer.boards().create(board, BoardSettings.community("Again", null)).owner());
        assertFalse(host.client().chats().listMembers(lounge, 1).items().contains(alice.address()));

        VerificationException replaced = assertThrows(VerificationException.class, () -> bob.client().contacts().resolve(alice.address(), true));
        assertTrue(replaced.is(VerificationException.Reason.ACCOUNT_REPLACED));
        assertTrue(bob.client().contacts().get(alice.address()).isReplaced());
        assertFalse(bob.client().contacts().isKeyChanged(alice.address()));
        assertNull(bob.client().contacts().issued(alice.address()));
        assertEquals(GrantStatus.REVOKED, newcomer.call(StandardMethod.RELATIONSHIPS_CHECK, AbstractMethods.parameters("grant", grant), GrantCheck.class).status());

        PeerAddress address = alice.address();
        assertFalse(bob.client().contacts().replace(address).isReplaced());
        bob.client().contacts().resolve(address, true);
    }

    @Test
    public void testNothingToCancel()
    {
        TestUser user = this.register("keep", this.home);
        assertFalse(user.client().settings().cancelErase());
        assertEquals(0, user.client().settings().getErase());
    }
}
