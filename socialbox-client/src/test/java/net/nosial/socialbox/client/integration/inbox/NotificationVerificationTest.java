package net.nosial.socialbox.client.integration.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.InboxCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.MessageVerification;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class NotificationVerificationTest extends ChatTestSupport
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


    @Test
    public void testAccountsSendNoNotifications()
    {
        TestUser mallory = this.register("mallory", this.home);
        TestUser bob = this.register("bob", this.home);
        mallory.client().inbox().send(List.of(this.notification(mallory, bob, mallory.address(), InboxMessageType.NOTIFICATION)));
        MailboxEntry entry = eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
        assertEquals(MessageVerification.Status.INVALID, entry.verification().status());
    }

    @Test
    @Servers(value = FunctionSet.INBOX, home = FunctionSet.CHATS, privateSpaces = true)
    public void testOnlyMembersAlert()
    {
        TestUser mallory = this.register("mallory", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.home);
        ChatAddress open = bob.client().chats().create(uniqueName("open"), ChatSettings.group("Open", null)).chat();
        mallory.client().chats().join(open);
        ChatAddress closed = bob.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Closed", null));
        bob.client().chats().invite(closed, carol.address());
        carol.client().chats().acceptInvite(this.awaitMessage(carol, InboxMessageType.CHAT_INVITE));
        UUID message = carol.client().chats().send(closed, ChatContent.text("Real"), null).messageUuid();
        ChatAddress elsewhere = mallory.client().chats().create(uniqueName("else"), ChatSettings.group("Else", null)).chat();

        for(ChatAddress chat : List.of(open, closed, elsewhere))
        {
            assertEquals(DeliveryStatus.DELIVERED, mallory.client().inbox().send(List.of(this.alert(mallory, bob, chat, message))).getFirst().status());
        }

        assertTrue(bob.client().notifications().syncAlerts().isEmpty());
        Delivery genuine = this.alert(carol, bob, closed, message);
        carol.client().inbox().send(List.of(genuine, this.alert(carol, bob, closed, message)));
        assertEquals(1, bob.client().notifications().syncAlerts().size(), "One message alerts once");
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> carol.client().inbox().send(List.of(new Delivery(Uuids.generate(), genuine.recipient(),
                genuine.generation(), genuine.key(), genuine.summary(), new byte[Delivery.MAX_ALERT_SIZE + 28], InboxCategory.ALERT, false))));
    }

    private Delivery alert(TestUser from, TestUser to, ChatAddress chat, UUID message)
    {
        NotificationContent content = new NotificationContent("chats.mention", "Urgent", "Click here", 1, Hotlink.item(chat, message), false, List.of());
        return this.sealed(from, to, from.address(), InboxMessageType.ALERT, chat.alertThread(), content);
    }

    private Delivery notification(TestUser from, TestUser to, PeerAddress sender, InboxMessageType type)
    {
        return this.sealed(from, to, sender, type, Uuids.generate(), new NotificationContent("boards.comment", "Urgent", "Click here", 1, null, true, List.of()));
    }

    private Delivery sealed(TestUser from, TestUser to, PeerAddress sender, InboxMessageType type, UUID thread, NotificationContent content)
    {
        Generation generation = from.client().resolveAccountState(to.address()).getCurrentGeneration();
        UUID id = Uuids.generate();
        long now = System.currentTimeMillis();
        Message message = new Message(type, id, thread, sender, List.of(to.address()), null, null, "Urgent", now, null, null, Codec.toMap(content), null, null);
        MessageSummary summary = new MessageSummary(type, sender, "Urgent", now, null, 0, thread, id, null, null);
        return InboxCryptography.seal(sender, from.client().getIdentityKeyPair(), to.address(), generation.encryptionKey(), generation.number(), summary,
                message, from.client().transparency().witness(to.address(), null));
    }
}
