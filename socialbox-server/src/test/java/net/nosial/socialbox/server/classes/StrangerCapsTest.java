package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.Delivery;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

public class StrangerCapsTest
{
    private static Delivery invitation(UUID deliveryUuid, PeerAddress recipient)
    {
        return new Delivery(deliveryUuid, recipient, 1, null, null, null, InboxCategory.INVITATION, false);
    }

    @Test
    public void testReusedIdIsCountedPerRecipient()
    {
        PeerAddress sender = PeerAddress.parse("mallory-" + UUID.randomUUID().toString().substring(0, 8) + "@example.org");
        PeerAddress dummy = PeerAddress.parse("dummy@example.org");
        PeerAddress victim = PeerAddress.parse("victim@example.org");
        int limit = Configuration.getInboxConfiguration().invitationsPerPairPerDay();

        for(int i = 0; i < limit; i++)
        {
            UUID deliveryUuid = UUID.randomUUID();
            assertNull(StrangerCaps.check(sender, invitation(deliveryUuid, dummy)));
            assertNull(StrangerCaps.check(sender, invitation(deliveryUuid, victim)));
        }

        UUID last = UUID.randomUUID();
        assertNotNull(StrangerCaps.check(sender, invitation(last, victim)));
        UUID resent = UUID.randomUUID();
        assertNotNull(StrangerCaps.check(sender, invitation(resent, dummy)));
    }

    private static PeerAddress freshSender()
    {
        return PeerAddress.parse("sender-" + UUID.randomUUID().toString().substring(0, 8) + "@example.org");
    }

    @Test
    public void testResendsAreFreeAndRefusalsStick()
    {
        PeerAddress sender = freshSender();
        PeerAddress victim = PeerAddress.parse("victim@example.org");
        int limit = Configuration.getInboxConfiguration().invitationsPerPairPerDay();
        UUID repeated = UUID.randomUUID();
        for(int i = 0; i < limit * 3; i++)
        {
            assertNull(StrangerCaps.check(sender, invitation(repeated, victim)));
        }

        for(int i = 1; i < limit; i++)
        {
            assertNull(StrangerCaps.check(sender, invitation(UUID.randomUUID(), victim)));
        }

        UUID refused = UUID.randomUUID();
        assertNotNull(StrangerCaps.check(sender, invitation(refused, victim)));
        assertNotNull(StrangerCaps.check(sender, invitation(refused, victim)));
        assertNull(StrangerCaps.check(sender, invitation(repeated, victim)), "the delivery let through before is still recognized");
    }

    @Test
    public void testCategoriesAndSelf()
    {
        PeerAddress sender = freshSender();
        PeerAddress victim = PeerAddress.parse("victim@example.org");
        int limit = Configuration.getInboxConfiguration().invitationsPerPairPerDay();
        for(int i = 0; i < limit; i++)
        {
            assertNull(StrangerCaps.check(sender, invitation(UUID.randomUUID(), victim)));
        }

        assertNotNull(StrangerCaps.check(sender, invitation(UUID.randomUUID(), victim)));
        assertNull(StrangerCaps.check(sender, new Delivery(UUID.randomUUID(), victim, 1, null, null, null, InboxCategory.NOTIFICATION, false)),
                "notifications have their own allowance");
        for(int i = 0; i < limit * 2; i++)
        {
            assertNull(StrangerCaps.check(sender, new Delivery(UUID.randomUUID(), victim, 1, null, null, null, InboxCategory.MESSAGE, false)));
            assertNull(StrangerCaps.check(sender, invitation(UUID.randomUUID(), sender)), "nobody is a stranger to themselves");
        }

        assertNull(StrangerCaps.check(sender, new Delivery(UUID.randomUUID(), victim, 1, null, null, null, null, false)));
    }
}
