package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.InboxCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.SendResult;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class InboxSendTest extends SocialboxTestCase
{
    @Test
    public void testRetryIsAppliedOnce()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        Delivery delivery = seal(alice, bob);
        assertEquals(DeliveryStatus.DELIVERED, alice.client().inbox().send(List.of(delivery)).getFirst().status());
        List<DeliveryResult> again = parallel(4, index -> alice.client().inbox().send(List.of(delivery)).getFirst());
        assertTrue(again.stream().allMatch(result -> result.status() == DeliveryStatus.DELIVERED), again.toString());

        List<InboxItem> items = bob.client().inbox().list(0, null).items().stream().filter(item -> delivery.deliveryUuid().equals(item.deliveryUuid()))
                .toList();
        assertEquals(1, items.size());
    }

    @Test
    public void testARepeatShowsNoBlock() throws InterruptedException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        bob.client().contacts().block(alice.address());
        Delivery delivery = seal(alice, bob);
        DeliveryResult first = alice.client().inbox().send(List.of(delivery)).getFirst();
        Thread.sleep(20);
        DeliveryResult again = alice.client().inbox().send(List.of(delivery)).getFirst();
        assertEquals(DeliveryStatus.DELIVERED, again.status());
        assertEquals(first.receipt().received(), again.receipt().received());
        assertTrue(bob.client().inbox().list(0, null).items().isEmpty());
    }

    @Test
    public void testBatchesAreCheckedWhole()
    {
        TestUser alice = this.register("alice", this.remote);
        TestUser bob = this.register("bob", this.remote);
        Delivery delivery = seal(alice, bob);
        Delivery liar = new Delivery(Uuids.generate(), delivery.recipient(), delivery.generation(), delivery.key(), delivery.summary(), delivery.body(),
                delivery.category(), true);
        int max = ProtocolConstant.MAX_RECIPIENTS.getInt();
        List<Delivery> tooMany = IntStream.rangeClosed(0, max).mapToObj(i -> new Delivery(Uuids.generate(), delivery.recipient(), delivery.generation(),
                delivery.key(), delivery.summary(), delivery.body(), delivery.category(), false)).toList();

        assertError(StandardError.LIMIT_EXCEEDED, () -> alice.client().inbox().send(List.<Delivery>of()));
        assertError(StandardError.LIMIT_EXCEEDED, () -> alice.client().inbox().send(tooMany));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().inbox().send(List.of(delivery, delivery)));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().inbox().send(List.of(delivery, liar)));
        assertTrue(bob.client().inbox().list(0, null).items().isEmpty());
    }

    @Test
    public void testResultsPerRecipient()
    {
        TestUser alice = this.register("alice", this.third);
        TestUser local = this.register("local", this.third);
        TestUser remote = this.register("remote", this.home);
        SendResult sent = alice.client().inbox().send(MailDraft.mail(List.of(local.address(), remote.address()), "Hello", "To two"));
        assertEquals(2, sent.results().size());
        assertEquals(local.address(), sent.results().get(0).recipient());
        assertEquals(DeliveryStatus.DELIVERED, sent.results().get(0).status());
        assertEquals(remote.address(), sent.results().get(1).recipient());

        PeerAddress ghost = randomAddress("ghost", this.third);
        List<DeliveryResult> unknown = alice.client().inbox().send(List.of(seal(alice, ghost, local)));
        assertEquals(1, unknown.size());
        assertEquals(DeliveryStatus.FAILED, unknown.getFirst().status());
        assertNotEquals(0, unknown.getFirst().error());

        List<UUID> ids = sent.results().stream().map(DeliveryResult::deliveryUuid).toList();
        UUID queued = ids.get(1);
        eventually(() -> alice.client().inbox().listDeliveries(List.of(queued)).stream().filter(result -> queued.equals(result.deliveryUuid()))
                .findFirst().map(DeliveryResult::status).orElse(null), status -> status == DeliveryStatus.DELIVERED);
        assertTrue(local.client().inbox().listDeliveries(ids).isEmpty());
    }

    @Test
    public void testOnlyAccountsSend()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        Delivery delivery = seal(alice, bob);
        SocialboxClient visitor = this.register("visitor", this.remote).client().forDomain(this.home);
        SocialboxClient anonymous = this.anonymous(this.home, TransportType.TCP);
        for(SocialboxClient caller : List.of(visitor, anonymous))
        {
            assertNoAccountRefusal(() -> caller.inbox().send(List.of(delivery)));
            assertNoAccountRefusal(() -> caller.inbox().listDeliveries(List.of(delivery.deliveryUuid())));
        }

        assertTrue(bob.client().inbox().list(0, null).items().isEmpty());
    }

    static Delivery seal(TestUser from, TestUser to)
    {
        return seal(from, to.address(), to);
    }

    static Delivery seal(TestUser from, PeerAddress address, TestUser keyHolder)
    {
        Generation generation = from.client().resolveAccountState(keyHolder.address()).getCurrentGeneration();
        UUID id = Uuids.generate();
        Message message = new Message(InboxMessageType.MAIL, id, id, from.address(), List.of(address), null, null, null, 5, null, null,
                Map.of(), null, null);
        MessageSummary summary = new MessageSummary(InboxMessageType.MAIL, from.address(), null, 5, null, 0, id, id, null, null);
        return InboxCryptography.seal(from.address(), from.client().getIdentityKeyPair(), address, generation.encryptionKey(), generation.number(),
                summary, message, address.equals(keyHolder.address()) ? from.client().transparency().witness(address, null) : null);
    }
}
