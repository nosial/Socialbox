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
        int limit = Configuration.getInt("inbox.invitations_per_pair_per_day");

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
}
