package net.nosial.socialbox.client.integration.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.InboxCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.MessageVerification;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Servers(FunctionSet.INBOX)
public class NotificationVerificationTest extends SocialboxTestCase
{
    @Test
    public void testAccountsCannotImpersonateTheirHost()
    {
        TestUser mallory = this.register("mallory", this.home);
        TestUser bob = this.register("bob", this.home);
        PeerAddress host = PeerAddress.host(this.home);
        Delivery forged = this.notification(mallory, bob, host, InboxMessageType.NOTIFICATION);
        mallory.client().inbox().send(List.of(forged));
        MailboxEntry entry = eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
        assertEquals(MessageVerification.Status.INVALID, entry.verification().status());
        assertEquals(0, bob.client().notifications().listEntries().stream().filter(notification -> notification.isVerified()).count());
    }

    @Test
    public void testCategoriesCannotBeSwapped()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        Delivery mail = this.notification(alice, bob, alice.address(), InboxMessageType.MAIL);
        Delivery relabeled = new Delivery(mail.deliveryUuid(), mail.recipient(), mail.generation(), mail.key(), mail.summary(), mail.body(),
                InboxCategory.NOTIFICATION, false);
        alice.client().inbox().send(List.of(relabeled));
        MailboxEntry entry = eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
        assertEquals(InboxCategory.NOTIFICATION, entry.item().category());
        assertEquals(MessageVerification.Status.INVALID, entry.verification().status());
    }

    /**
     * Creates a sealed inbox delivery containing notification content for the specified recipient.
     *
     * @param from The test user whose client signs and seals the delivery.
     * @param to The recipient test user.
     * @param sender The sender address recorded in the message and summary.
     * @param type The inbox message type to assign to the message and summary.
     * @return The sealed delivery addressed to the recipient.
     */
    private Delivery notification(TestUser from, TestUser to, PeerAddress sender, InboxMessageType type)
    {
        Generation generation = from.client().resolveAccountState(to.address()).getCurrentGeneration();
        UUID id = Uuids.generate();
        long now = System.currentTimeMillis();
        NotificationContent content = new NotificationContent("boards.comment", "Urgent", "Click here", 1, null, true, List.of());
        Message message = new Message(type, id, id, sender, List.of(to.address()), null, null, "Urgent", now, null, null, Codec.toMap(content), null, null);
        MessageSummary summary = new MessageSummary(type, sender, "Urgent", now, null, 0, id, id, null, null);
        return InboxCryptography.seal(sender, from.client().getIdentityKeyPair(), to.address(), generation.encryptionKey(), generation.number(), summary,
                message, from.client().transparency().witness(to.address(), null));
    }
}
