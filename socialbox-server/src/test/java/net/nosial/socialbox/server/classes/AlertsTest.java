package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.server.classes.configuration.StoreConfiguration;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.enums.ServerLimit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AlertsTest
{
    private static final PeerAddress BOB = PeerAddress.parse("bob@coffee.com");

    @TempDir
    Path directory;

    @BeforeEach
    public void open()
    {
        TransientStore.open(new StoreConfiguration(this.directory, 64L * 1024 * 1024, 128, StoreConfiguration.Durability.GROUP, 2, 3_600_000));
    }

    @AfterEach
    public void close()
    {
        TransientStore.shutdown();
    }

    private static UUID add(UUID account, String origin)
    {
        UUID itemUuid = Uuids.generate();
        Alerts.add(account, itemUuid, new Delivery(Uuids.generate(), BOB, 1, null, new byte[]{1}, new byte[]{2, 3}, InboxCategory.ALERT, false), origin);
        return itemUuid;
    }

    @Test
    public void testFloodingDomainLosesItsOwn()
    {
        UUID account = UUID.randomUUID();
        int max = Configuration.getLimitsConfiguration().getInt(ServerLimit.ALERTS_MAX);
        UUID early = add(account, "coffee.com");
        for(int i = 0; i < max * 2; i++)
        {
            add(account, "flood.example");
        }

        UUID late = add(account, "teapot.com");
        List<InboxItem> held = Alerts.list(account, 0, max * 2).items();
        assertEquals(max, held.size());
        assertEquals(early, held.getFirst().itemUuid());
        assertEquals(late, held.getLast().itemUuid());
    }

    @Test
    public void testPositions()
    {
        UUID account = UUID.randomUUID();
        add(account, "coffee.com");
        UUID second = add(account, "coffee.com");
        CursorPage<InboxItem> first = Alerts.list(account, 0, 1);
        assertTrue(first.more());
        InboxItem next = Alerts.list(account, first.cursor(), 10).items().getFirst();
        assertEquals(second, next.itemUuid());
        assertArrayEquals(new byte[]{2, 3}, next.body());

        long head = Alerts.head(account);
        assertFalse(Alerts.list(account, head, 10).reset());
        assertTrue(Alerts.list(account, head + 1, 10).reset(), "A position never given out starts over");

        Alerts.erase(account);
        assertTrue(Alerts.list(account, 0, 10).items().isEmpty());
        assertFalse(Alerts.list(account, head, 10).reset(), "What is gone is no reason to start over");
    }
}
