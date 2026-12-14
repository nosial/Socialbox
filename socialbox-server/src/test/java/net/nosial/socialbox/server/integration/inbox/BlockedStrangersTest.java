package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BlockedStrangersTest extends SocialboxTestCase
{
    @Test
    public void testBlockingStrangers()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        bob.client().contacts().block(alice.address());
        assertNull(bob.client().contacts().get(alice.address()));
        assertTrue(bob.client().contacts().isBlocked(alice.address()));
        assertTrue(bob.client().contacts().blocked().contains(alice.address()));

        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Spam", "Buy now"));
        bob.client().inbox().sync();
        assertTrue(bob.client().inbox().listEntries().isEmpty());

        bob.client().contacts().unblock(alice.address());
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hello", "Sorry"));
        assertTrue(eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).stream().anyMatch(entry ->
                "Hello".equals(entry.summary().subject())));
        assertFalse(bob.client().contacts().isBlocked(alice.address()));
    }
}
