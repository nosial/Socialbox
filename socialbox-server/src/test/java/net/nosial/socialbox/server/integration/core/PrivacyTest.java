package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ContactLink;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PrivacyTest extends SocialboxTestCase
{
    @Test
    public void testHiddenAccountLooksUnknown()
    {
        TestUser bob = this.registerHidden("bob", TestServers.COFFEE);
        TestUser carol = this.register("carol", TestServers.COFFEE);
        TestUser dave = this.register("dave", TestServers.TEAPOT);
        PeerAddress nobody = randomAddress("nobody", TestServers.COFFEE);

        for(TestUser stranger : List.of(carol, dave))
        {
            SocialboxException hidden = assertThrows(SocialboxException.class, () -> stranger.client().resolvePeer(bob.address()));
            SocialboxException unknown = assertThrows(SocialboxException.class, () -> stranger.client().resolvePeer(nobody));
            assertEquals(StandardError.PEER_NOT_FOUND, hidden.getError());
            assertEquals(unknown.getError(), hidden.getError());
            assertEquals(unknown.getMessage().replace(nobody.toString(), "?"), hidden.getMessage().replace(bob.address().toString(), "?"));
            assertError(StandardError.PEER_NOT_FOUND, () -> stranger.client().getAccountLog(bob.address(), 0));
        }

        assertError(StandardError.PEER_NOT_FOUND, () -> this.anonymous(TestServers.COFFEE, TransportType.TCP).resolvePeer(bob.address()));
        assertEquals(bob.address(), bob.client().resolvePeer(bob.address()).address());
    }

    @Test
    public void testContactLinkAndRevoke()
    {
        TestUser bob = this.registerHidden("bob", TestServers.COFFEE);
        TestUser carol = this.registerHidden("carol", TestServers.TEAPOT);
        ContactLink link = bob.client().contacts().createLink();
        ContactLink shared = ContactLink.parse(link.toString());
        assertEquals(link.address(), shared.address());

        carol.client().contacts().openLink(shared);
        carol.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hi", "Found you through your link"));
        assertFalse(eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).isEmpty());

        bob.client().inbox().send(MailDraft.mail(List.of(carol.address()), "Re: Hi", "Hello back"));
        assertFalse(eventually(() -> carol.client().inbox().sync(), entries -> !entries.isEmpty()).isEmpty());

        assertTrue(bob.client().contacts().revokeLink(link.pass().passUuid()));
        TestUser dave = this.register("dave", TestServers.COFFEE);
        assertError(StandardError.PEER_NOT_FOUND, () -> dave.client().resolvePeer(bob.address(), link.pass()));
    }

    @Test
    public void testDiscoverableSwitch()
    {
        TestUser bob = this.registerHidden("bob", TestServers.COFFEE);
        TestUser carol = this.register("carol", TestServers.COFFEE);
        bob.client().settings().setDiscoverable(true);
        assertEquals(bob.address(), carol.client().resolvePeer(bob.address()).address());

        bob.client().settings().setDiscoverable(false);
        TestUser dave = this.register("dave", TestServers.COFFEE);
        assertError(StandardError.PEER_NOT_FOUND, () -> dave.client().resolvePeer(bob.address()));
    }
}
