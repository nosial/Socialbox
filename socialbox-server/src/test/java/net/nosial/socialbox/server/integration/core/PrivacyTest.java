package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ContactLink;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class PrivacyTest extends SocialboxTestCase
{
    @Test
    public void testHiddenAccountLooksUnknown()
    {
        TestUser bob = this.registerHidden("bob", this.home);
        TestUser carol = this.register("carol", this.home);
        TestUser dave = this.register("dave", this.remote);
        PeerAddress nobody = randomAddress("nobody", this.home);

        for(TestUser stranger : List.of(carol, dave))
        {
            SocialboxException hidden = assertThrows(SocialboxException.class, () -> stranger.client().resolvePeer(bob.address()));
            SocialboxException unknown = assertThrows(SocialboxException.class, () -> stranger.client().resolvePeer(nobody));
            assertEquals(StandardError.PEER_NOT_FOUND, hidden.getError());
            assertEquals(unknown.getError(), hidden.getError());
            assertEquals(unknown.getMessage().replace(nobody.toString(), "?"), hidden.getMessage().replace(bob.address().toString(), "?"));
            assertError(StandardError.PEER_NOT_FOUND, () -> stranger.client().getAccountLog(bob.address(), 0));
        }

        assertError(StandardError.PEER_NOT_FOUND, () -> this.anonymous(this.home, TransportType.TCP).resolvePeer(bob.address()));
        assertEquals(bob.address(), bob.client().resolvePeer(bob.address()).address());
    }

    @Test
    public void testContactLinkAndRevoke()
    {
        TestUser bob = this.registerHidden("bob", this.home);
        TestUser carol = this.registerHidden("carol", this.remote);
        ContactLink link = bob.client().contacts().createLink();
        ContactLink shared = ContactLink.parse(link.toString());
        assertEquals(link.address(), shared.address());

        carol.client().contacts().openLink(shared);
        carol.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hi", "Found you through your link"));
        assertFalse(eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).isEmpty());

        bob.client().inbox().send(MailDraft.mail(List.of(carol.address()), "Re: Hi", "Hello back"));
        assertFalse(eventually(() -> carol.client().inbox().sync(), entries -> !entries.isEmpty()).isEmpty());

        assertTrue(bob.client().contacts().revokeLink(link.pass().passUuid()));
        TestUser dave = this.register("dave", this.home);
        assertError(StandardError.PEER_NOT_FOUND, () -> dave.client().resolvePeer(bob.address(), link.pass()));
    }

    @Test
    public void testDiscoverableSwitch()
    {
        TestUser bob = this.registerHidden("bob", this.home);
        TestUser carol = this.register("carol", this.home);
        bob.client().settings().setDiscoverable(true);
        assertEquals(bob.address(), carol.client().resolvePeer(bob.address()).address());

        bob.client().settings().setDiscoverable(false);
        TestUser dave = this.register("dave", this.home);
        assertError(StandardError.PEER_NOT_FOUND, () -> dave.client().resolvePeer(bob.address()));
    }

    @Test
    public void testLinkPassFromEveryDomain()
    {
        TestUser bob = this.registerHidden("bob", this.home);
        TestUser other = this.registerHidden("other", this.home);
        PeerAddress nobody = randomAddress("nobody", this.home);
        ReachPass pass = bob.client().contacts().createLink().pass();
        ReachPass otherPass = other.client().contacts().createLink().pass();
        byte[] flipped = pass.token().clone();
        flipped[0] ^= 1;
        ReachPass tampered = new ReachPass(pass.passUuid(), pass.type(), flipped, pass.grant());
        ReachPass renamed = new ReachPass(UUID.randomUUID(), pass.type(), pass.token(), pass.grant());

        List<TestUser> holders = List.of(this.registerHidden("holder", this.remote), this.registerHidden("holder", this.third),
                this.registerHidden("holder", this.fourth), this.registerHidden("holder", this.home));
        for(TestUser holder : holders)
        {
            assertEquals(bob.address(), holder.client().resolvePeer(bob.address(), pass).address());
            for(ReachPass bad : List.of(tampered, renamed, otherPass))
            {
                assertLooksUnknown(holder, bob.address(), bad, nobody);
            }
        }

        assertTrue(bob.client().contacts().revokeLink(pass.passUuid()));
        for(TestUser holder : holders)
        {
            assertLooksUnknown(holder, bob.address(), pass, nobody);
        }

        assertEquals(other.address(), holders.getFirst().client().resolvePeer(other.address(), otherPass).address());
    }

    private static void assertLooksUnknown(TestUser holder, PeerAddress target, ReachPass pass, PeerAddress nobody)
    {
        SocialboxException hidden = assertThrows(SocialboxException.class, () -> holder.client().resolvePeer(target, pass));
        SocialboxException unknown = assertThrows(SocialboxException.class, () -> holder.client().resolvePeer(nobody, pass));
        assertEquals(StandardError.PEER_NOT_FOUND, hidden.getError());
        assertEquals(unknown.getMessage().replace(nobody.toString(), "?"), hidden.getMessage().replace(target.toString(), "?"));
    }
}
