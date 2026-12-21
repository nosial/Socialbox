package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.InboxCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import net.nosial.socialbox.enums.TransportType;

@Servers(FunctionSet.INBOX)
public class MaliciousInboxTest extends SocialboxTestCase
{
    @Test
    public void testMalformedDeliveries()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.home);
        Generation generation = alice.client().resolveAccountState(bob.address()).getCurrentGeneration();
        UUID id = Uuids.generate();
        Message message = new Message(InboxMessageType.MAIL, id, id, alice.address(), List.of(bob.address()), null, null, null, 5, null, null,
                Map.of(), null, null);
        MessageSummary summary = new MessageSummary(InboxMessageType.MAIL, alice.address(), null, 5, null, 0, id, id, null, null);
        Delivery valid = InboxCryptography.seal(alice.address(), alice.client().getIdentityKeyPair(), bob.address(), generation.encryptionKey(),
                generation.number(), summary, message, alice.client().transparency().witness(bob.address(), null));

        Delivery unpadded = new Delivery(valid.deliveryUuid(), valid.recipient(), valid.generation(), valid.key(), Arrays.copyOf(valid.summary(), 300),
                valid.body(), valid.category(), false);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().inbox().send(List.of(unpadded)));

        Delivery misaddressed = new Delivery(valid.deliveryUuid(), carol.address(), valid.generation(), valid.key(), valid.summary(), valid.body(), valid.category(), false);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().inbox().send(List.of(misaddressed)));

        Delivery unknownGeneration = new Delivery(valid.deliveryUuid(), valid.recipient(), 99, valid.key(), valid.summary(), valid.body(),
                valid.category(), false);
        DeliveryResult result = alice.client().inbox().send(List.of(unknownGeneration)).getFirst();
        assertEquals(DeliveryStatus.FAILED, result.status());
        assertEquals(StandardError.RPC_INVALID_ARGUMENTS.getCode(), result.error());

        Delivery unknownType = new Delivery(valid.deliveryUuid(), valid.recipient(), valid.generation(), valid.key(), valid.summary(), valid.body(),
                InboxCategory.UNKNOWN, false);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().inbox().send(List.of(unknownType)));

        Delivery tooLarge = new Delivery(valid.deliveryUuid(), valid.recipient(), valid.generation(), valid.key(), valid.summary(),
                new byte[8 * 1024 * 1024 + 28], valid.category(), false);
        assertThrows(RuntimeException.class, () -> alice.client().inbox().send(List.of(tooLarge)));
    }

    @Test
    public void testOnlyHostsDeliver()
    {
        TestUser bob = this.register("bob", this.home);
        TestUser john = this.register("john", this.remote);
        Map<String, Object> parameters = Map.of("deliveries", List.of());
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> bob.client().call(StandardMethod.INBOX_DELIVER, parameters, Object.class));
        SocialboxClient visiting = john.client().forDomain(this.home);
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> visiting.call(StandardMethod.INBOX_DELIVER, parameters, Object.class));
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> visiting.inbox().list(0, null));
    }

    @Test
    public void testOnlyAccountsUnsubscribe()
    {
        TestUser bob = this.register("bob", this.home);
        SocialboxClient stranger = this.anonymous(this.home, TransportType.TCP);
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> stranger.call(StandardMethod.NOTIFICATIONS_MUTE, Map.of("thread_uuids",
                List.of(Uuids.generate()), "muted", true), Object.class));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> bob.client().notifications().mute(this.home, List.of(new UUID(0, 0)),
                true));
    }
}
