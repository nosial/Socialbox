package net.nosial.socialbox.client.integration.sync;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailFolder;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ConcurrentStateTest extends SocialboxTestCase
{

    @Test
    public void testConcurrentStateChangesMerge() throws Exception
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        assertEquals(DeliveryStatus.DELIVERED, alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hi", "Two devices"))
                .results().getFirst().status());
        SocialboxClient laptop = this.track(SocialboxClient.builder().identity(bob.identity()).transport(TransportType.HTTP).connect());
        MailboxEntry onPhone = eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
        MailboxEntry onLaptop = eventually(() -> laptop.inbox().sync(), entries -> !entries.isEmpty()).getFirst();

        for(int round = 0; round < 5; round++)
        {
            String phoneFlag = "phone-" + round;
            String laptopFlag = "laptop-" + round;
            CompletableFuture<Void> phone = CompletableFuture.runAsync(() -> bob.client().inbox().setFlag(onPhone, phoneFlag, true));
            CompletableFuture<Void> other = CompletableFuture.runAsync(() -> laptop.inbox().setFlag(onLaptop, laptopFlag, true));
            phone.join();
            other.join();
            bob.client().sync().invalidate();
            List<String> flags = bob.client().inbox().getState(onPhone).flags();
            assertTrue(flags.contains(phoneFlag) && flags.contains(laptopFlag), "both devices' flags are kept: " + flags);
        }

        assertTrue(!bob.client().inbox().getState(onPhone).flags().contains(MailFolder.FLAG_ANSWERED));
    }
}
