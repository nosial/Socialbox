package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class InboxMailboxTest extends SocialboxTestCase
{
    @Test
    public void testItemsAreTheAccountsOwn()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.home);
        Delivery delivery = InboxSendTest.seal(alice, bob);
        alice.client().inbox().send(List.of(delivery));
        UUID item = bob.client().inbox().list(0, null).items().getFirst().itemUuid();

        assertTrue(carol.client().inbox().get(List.of(item)).isEmpty());
        assertTrue(carol.client().inbox().delete(List.of(item)).isEmpty());
        assertTrue(alice.client().inbox().get(List.of(item)).isEmpty());
        assertEquals(1, bob.client().inbox().get(List.of(item)).size());
        assertEquals(1, bob.client().inbox().list(0, null).items().size());
    }

    @Test
    public void testDeleteIsSafeToRepeat()
    {
        TestUser alice = this.register("alice", this.remote);
        TestUser bob = this.register("bob", this.remote);
        alice.client().inbox().send(List.of(InboxSendTest.seal(alice, bob)));
        UUID item = bob.client().inbox().list(0, null).items().getFirst().itemUuid();

        assertFalse(bob.client().inbox().delete(List.of(item, Uuids.generate())).isEmpty());
        assertTrue(bob.client().inbox().delete(List.of(item)).isEmpty());
        assertTrue(bob.client().inbox().get(List.of(item)).isEmpty());
        assertTrue(bob.client().inbox().delete(List.of(new UUID(0, 0), new UUID(-1, -1))).isEmpty());
    }

    @Test
    public void testPagingAndLimits()
    {
        TestUser alice = this.register("alice", this.third);
        TestUser bob = this.register("bob", this.third);
        IntStream.range(0, 4).forEach(i -> alice.client().inbox().send(List.of(InboxSendTest.seal(alice, bob))));

        List<UUID> seen = new ArrayList<>();
        long after = 0;
        while(true)
        {
            CursorPage<InboxItem> page = bob.client().inbox().list(after, 1);
            assertTrue(page.items().size() <= 1);
            page.items().forEach(item -> seen.add(item.itemUuid()));
            if(!page.more())
            {
                break;
            }

            assertTrue(page.cursor() > after, "the cursor went backwards");
            after = page.cursor();
        }

        assertEquals(4, seen.size());
        assertEquals(4, seen.stream().distinct().count());
        assertTrue(bob.client().inbox().list(Long.MAX_VALUE, null).items().isEmpty());

        int max = ProtocolConstant.INBOX_MAX_DELIVERIES.getInt();
        assertError(StandardError.LIMIT_EXCEEDED, () -> bob.client().inbox().get(IntStream.rangeClosed(0, max).mapToObj(i -> Uuids.generate())
                .toList()));
    }

    @Test
    public void testAcksAndCallers()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        SocialboxClient laptop = this.signIn(bob.identity());
        alice.client().inbox().send(List.of(InboxSendTest.seal(alice, bob)));
        for(long position : new long[]{-1, 0, 1, Long.MAX_VALUE})
        {
            assertCleanAnswer("an ack at " + position, () -> bob.client().inbox().ack(position));
        }

        bob.client().requestCleanup();
        assertEquals(1, laptop.inbox().list(0, null).items().size());

        SocialboxClient visitor = this.register("visitor", this.remote).client().forDomain(this.home);
        for(SocialboxClient caller : List.of(visitor, this.anonymous(this.home, TransportType.TCP)))
        {
            assertNoAccountRefusal(() -> caller.inbox().list(0, null));
            assertNoAccountRefusal(() -> caller.inbox().get(List.of(Uuids.generate())));
            assertNoAccountRefusal(() -> caller.inbox().delete(List.of(Uuids.generate())));
            assertNoAccountRefusal(() -> caller.call(StandardMethod.INBOX_ACK, Map.of("position", 1L), Boolean.class));
        }
    }
}
