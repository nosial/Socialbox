package net.nosial.socialbox.client.integration.inbox;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.InboxMethods;
import net.nosial.socialbox.client.objects.inbox.ContactRule;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailFolder;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.MailboxState;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.Folder;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.portable.MailFileInterface;
import net.nosial.socialbox.objects.shareables.Shareable;
import net.nosial.socialbox.client.objects.inbox.MailLabel;
import net.nosial.socialbox.client.objects.inbox.MailRule;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.client.objects.inbox.SendResult;
import net.nosial.socialbox.client.objects.inbox.SentReceipts;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.AccentColor;
import net.nosial.socialbox.objects.inbox.ReadReceipt;
import java.util.UUID;
import net.nosial.socialbox.enums.Encoding;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class MailboxStateTest extends SocialboxTestCase
{
    @Test
    public void testRulesAndLabelsOnEverySession()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        SocialboxClient laptop = this.signIn(bob.identity());
        Folder bills = bob.client().inbox().createFolder("Bills", null);
        MailLabel money = new MailLabel(UUID.randomUUID(), "Money", AccentColor.GREEN);
        bob.client().inbox().saveLabel(money);
        bob.client().inbox().saveRule(new MailRule(UUID.randomUUID(), "Invoices", 0, true, MailRule.Match.ALL,
                List.of(new MailRule.Condition(MailRule.Field.SUBJECT, "invoice")), bills.folderUuid(), List.of(money.labelUuid().toString()), List.of(), false));

        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Invoice 12", "Due soon"));
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Lunch", "Noon?"));
        laptop.inbox().sync();
        List<MailboxEntry> filed = laptop.inbox().listEntries(bills.folderUuid());
        assertEquals(1, filed.size());
        assertEquals("Invoice 12", filed.getFirst().summary().subject());
        assertEquals(List.of(money), laptop.inbox().listLabels());

        // The first change records what the rule gave the message, so taking the rule away keeps the label, and the
        // message goes back to where routing files it
        laptop.inbox().setFlag(filed.getFirst(), MailFolder.FLAG_SEEN, true);
        bob.client().inbox().deleteRule(bob.client().inbox().listRules().getFirst().ruleUuid());
        MailboxEntry onPhone = bob.client().inbox().sync().stream().filter(entry -> "Invoice 12".equals(entry.summary().subject())).findFirst().orElseThrow();
        assertEquals(List.of(money.labelUuid().toString()), bob.client().inbox().getState(onPhone).labels());
        assertEquals(2, bob.client().inbox().listEntries(MailFolder.INBOX).size());
    }

    @Test
    public void testClearedLabelsStayCleared()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        SocialboxClient laptop = this.signIn(bob.identity());
        MailLabel money = new MailLabel(UUID.randomUUID(), "Money", AccentColor.GREEN);
        bob.client().inbox().saveLabel(money);
        bob.client().inbox().saveRule(new MailRule(UUID.randomUUID(), "Invoices", 0, true, MailRule.Match.ALL,
                List.of(new MailRule.Condition(MailRule.Field.SUBJECT, "invoice")), null, List.of(money.labelUuid().toString()), List.of(), false));
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Invoice 12", "Due soon"));
        MailboxEntry entry = bob.client().inbox().sync().stream().filter(mail -> "Invoice 12".equals(mail.summary().subject())).findFirst().orElseThrow();
        assertEquals(List.of(money.labelUuid().toString()), bob.client().inbox().getState(entry).labels());

        bob.client().inbox().setState(entry, MailboxState.DEFAULT);
        assertTrue(bob.client().inbox().getState(entry).labels().isEmpty());
        assertTrue(eventually(() -> laptop.inbox().getState(entry), state -> state.labels().isEmpty()).labels().isEmpty());
    }

    @Test
    public void testReadReceiptsCountOncePerRecipient()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.home);
        SendResult sent = alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Read me", "Please").withReadReceipt(true));

        MailboxEntry entry = bob.client().inbox().sync().stream().filter(candidate -> "Read me".equals(candidate.summary().subject())).findFirst().orElseThrow();
        OpenedMessage opened = bob.client().inbox().open(entry);
        assertTrue(bob.client().inbox().sendReadReceipt(opened));
        assertFalse(bob.client().inbox().sendReadReceipt(opened));

        // Someone the message never went to cannot claim to have read it
        carol.client().inbox().send(new MailDraft(InboxMessageType.RECEIPT, List.of(alice.address()), null, null, null, null,
                Codec.toMap(new ReadReceipt(sent.messageUuid(), 1)), null, null, null, null, null));

        MailboxEntry own = alice.client().inbox().sync().stream().filter(candidate -> sent.sentDeliveryUuid().equals(candidate.item().deliveryUuid()))
                .findFirst().orElseThrow();
        SentReceipts receipts = alice.client().inbox().getReadReceipts(own);
        assertEquals(Set.of(bob.address().toString()), receipts.read().keySet());
        assertTrue(alice.client().inbox().listEntries().stream().noneMatch(candidate -> candidate.summary() != null && candidate.summary().type() == InboxMessageType.RECEIPT));
    }

    @Test
    public void testReceiptsOutsideTheirTimeAreIgnored()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        long before = System.currentTimeMillis() - 3_600_000;
        SendResult sent = alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Read me", "Please").withReadReceipt(true));

        for(long read : new long[]{before, System.currentTimeMillis() + 3_600_000})
        {
            bob.client().inbox().send(new MailDraft(InboxMessageType.RECEIPT, List.of(alice.address()), null, null, null, null,
                    Codec.toMap(new ReadReceipt(sent.messageUuid(), read)), null, null, null, null, null));
        }

        MailboxEntry own = this.sentCopy(alice, sent);
        assertTrue(alice.client().inbox().getReadReceipts(own).read().isEmpty());

        MailboxEntry entry = bob.client().inbox().sync().stream().filter(candidate -> "Read me".equals(candidate.summary().subject())).findFirst().orElseThrow();
        assertTrue(bob.client().inbox().sendReadReceipt(bob.client().inbox().open(entry)));
        alice.client().inbox().sync();
        assertEquals(Set.of(bob.address().toString()), alice.client().inbox().getReadReceipts(own).read().keySet());

        alice.client().inbox().deleteForGood(List.of(own));
        assertNull(alice.client().sync().get(InboxMethods.RECEIPTS, sent.messageUuid().toString()));
    }

    @Test
    public void testRulesNeverHideOrAnswer()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);

        bob.client().inbox().saveRule(new MailRule(UUID.randomUUID(), "Lost", 0, true, MailRule.Match.ALL,
                List.of(new MailRule.Condition(MailRule.Field.SUBJECT, "hello")), UUID.randomUUID(), List.of(), List.of(), false));

        UUID ruleUuid = UUID.randomUUID();
        MailRule answering = new MailRule(ruleUuid, "Answer", 1, true, MailRule.Match.ALL, List.of(new MailRule.Condition(MailRule.Field.SUBJECT, "hello")),
                null, List.of(), List.of(MailFolder.ANSWER_PREFIX + "accept"), false);
        assertThrows(IllegalArgumentException.class, () -> bob.client().inbox().saveRule(answering));
        bob.client().sync().put(InboxMethods.RULES, ruleUuid.toString(), Codec.encode(Encoding.MSGPACK, answering));

        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hello", "There"));
        MailboxEntry entry = bob.client().inbox().sync().getFirst();
        assertEquals(1, bob.client().inbox().listEntries(MailFolder.INBOX).size());
        assertNull(bob.client().inbox().getAnswer(entry));
    }

    private MailboxEntry sentCopy(TestUser sender, SendResult sent)
    {
        return eventually(() -> sender.client().inbox().sync().stream().filter(candidate -> sent.sentDeliveryUuid().equals(candidate.item().deliveryUuid()))
                .findFirst().orElse(null), candidate -> candidate != null);
    }

    @Test
    public void testEverySession()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        SocialboxClient laptop = this.signIn(bob.identity());
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Report", "Attached soon"));

        MailboxEntry onPhone = bob.client().inbox().sync().getFirst();
        MailboxEntry onLaptop = laptop.inbox().sync().getFirst();
        assertEquals(onPhone.item().deliveryUuid(), onLaptop.item().deliveryUuid());
        assertTrue(onLaptop.verification().isVerified());

        Folder projects = bob.client().inbox().createFolder("Projects", null);
        bob.client().inbox().move(onPhone, projects.folderUuid());
        bob.client().inbox().setFlag(onPhone, MailFolder.FLAG_SEEN, true);
        MailboxState state = laptop.inbox().getState(onLaptop);
        assertEquals(projects.folderUuid(), state.folderUuid());
        assertTrue(state.hasFlag(MailFolder.FLAG_SEEN));
        assertEquals(1, laptop.inbox().listEntries(projects.folderUuid()).size());

        laptop.inbox().deleteForGood(List.of(onLaptop));
        bob.client().inbox().sync();
        assertTrue(bob.client().inbox().listEntries().isEmpty());
    }

    @Test
    public void testRoutingAndBlocks() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        Path source = Files.createTempFile("route", ".bin");
        Files.write(source, Cryptography.randomBytes(1_000));
        FileEntry file = alice.client().files().upload(source, "notes.bin", "application/octet-stream", null);
        alice.client().inbox().shareFiles(List.of(bob.address()), List.of(file.reference()), null);
        MailboxEntry shared = bob.client().inbox().sync().getFirst();
        assertEquals(List.of(shared), bob.client().inbox().listEntries(MailFolder.SHARED));

        bob.client().inbox().setRoute(InboxCategory.SHARE, MailFolder.ARCHIVE);
        SocialboxClient laptop = this.signIn(bob.identity());
        laptop.inbox().sync();
        assertEquals(1, laptop.inbox().listEntries(MailFolder.ARCHIVE).size());

        bob.client().inbox().setContactRule(new ContactRule(alice.address(), List.of(InboxCategory.MESSAGE), null));
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Spam", "Buy now"));
        assertTrue(bob.client().inbox().sync().isEmpty());
        assertTrue(bob.client().inbox().listEntries(MailFolder.INBOX).isEmpty());
        Files.deleteIfExists(source);
    }

    @Test
    public void testMailFile() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        Path source = Files.createTempFile("mailfile", ".bin");
        byte[] content = Cryptography.randomBytes(2_000);
        Files.write(source, content);
        FileEntry file = alice.client().files().upload(source, "notes.bin", "application/octet-stream", null);
        alice.client().inbox().send(new MailDraft(InboxMessageType.MAIL, List.of(bob.address()), null, null, "Keep this", "Archive me", null,
                Shareable.files(List.of(file.reference())), null, null, null, null));
        MailboxEntry entry = bob.client().inbox().sync().getFirst();

        byte[] exported = bob.client().inbox().exportMessage(entry, true, "correct horse");
        MailFileInterface opened = InboxMethods.importMessage(exported, "correct horse");
        assertEquals("Archive me", opened.decodeMessage().content().get("text"));
        assertArrayEquals(content, opened.files().getFirst().data());
        assertTrue(opened.verified());
        assertCryptography(() -> InboxMethods.importMessage(exported, "wrong"));

        byte[] plain = bob.client().inbox().exportMessage(entry, false, null);
        MailFileInterface clear = MailFileInterface.fromBytes(plain, null);
        byte[] altered = clear.message().clone();
        altered[altered.length - 1] ^= 1;
        assertFalse(new MailFileInterface(clear.recipient(), clear.origin(), clear.received(), clear.summary(), clear.stamp(), altered, clear.verified(),
                clear.exported(), clear.files(), clear.authors()).check());
        Files.deleteIfExists(source);
    }

    @Test
    public void testDrafts()
    {
        TestUser bob = this.register("bob", this.home);
        String id = bob.client().inbox().saveDraft(null, MailDraft.mail(List.of(bob.address()), "Note", "Remember the milk"));
        SocialboxClient laptop = this.signIn(bob.identity());
        assertEquals("Remember the milk", laptop.inbox().listDrafts().get(id).text());
        assertTrue(laptop.inbox().deleteDraft(id));
        assertNull(bob.client().inbox().listDrafts().get(id));
    }
}
