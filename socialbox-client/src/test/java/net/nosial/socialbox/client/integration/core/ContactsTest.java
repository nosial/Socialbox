package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ContactsTest extends SocialboxTestCase
{
    @Test
    public void testContactsByInteraction()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        BoardAddress board = alice.client().boards().create("talk" + System.nanoTime() % 100000, BoardSettings.community("Talk", null)).board();
        alice.client().boards().post(board, "Hi", "Hello everyone", List.of());

        assertTrue(bob.client().boards().listPosts(board, BoardSort.NEW, 1).items().stream().allMatch(view -> bob.client().boards().verify(view)));
        assertNull(bob.client().contacts().get(alice.address()));
        assertNotNull(bob.client().contacts().getPeerCache().get(alice.address()));

        bob.client().inbox().send(MailDraft.mail(List.of(alice.address()), "Hi", "Nice post"));
        assertNotNull(bob.client().contacts().get(alice.address()));
    }
}
