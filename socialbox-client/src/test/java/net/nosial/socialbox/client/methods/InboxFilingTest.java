package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.client.objects.inbox.ContactRule;
import net.nosial.socialbox.client.objects.inbox.InboxPreferences;
import net.nosial.socialbox.client.objects.inbox.MailFolder;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.MailboxState;
import net.nosial.socialbox.client.objects.inbox.MessageVerification;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.inbox.InboxStamp;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class InboxFilingTest
{
    private static final PeerAddress ALICE = PeerAddress.parse("alice@coffee.com");
    private static final UUID GONE = UUID.randomUUID();
    private static final UUID KEPT = UUID.randomUUID();
    private static final Set<UUID> FOLDERS = Set.of(KEPT);

    private static MailboxEntry entry()
    {
        UUID id = UUID.randomUUID();
        InboxItem item = new InboxItem(UUID.randomUUID(), id, 0, null, null, 0, "coffee.com", 1, 1, false, InboxCategory.MESSAGE, false);
        MessageSummary summary = new MessageSummary(InboxMessageType.MAIL, ALICE, "Hi", 1, null, 0, id, id, null, null);
        InboxStamp stamp = new InboxStamp(ALICE, PeerAddress.parse("bob@teapot.com"), id, id, InboxCategory.MESSAGE, null, null, 1, null, null, null);
        return new MailboxEntry(item, summary, stamp, null, new MessageVerification(MessageVerification.Status.VERIFIED, null, null, 0));
    }

    @Test
    public void testAMissingFolderNeverHidesAMessage()
    {
        MailboxEntry entry = entry();

        assertEquals(MailFolder.ARCHIVE, InboxMethods.folderOf(entry, new MailboxState(GONE, null, null), null, null, List.of(), FOLDERS));
        assertEquals(KEPT, InboxMethods.folderOf(entry, new MailboxState(KEPT, null, null), null, null, List.of(), FOLDERS));

        Map<PeerAddress, ContactRule> rules = Map.of(ALICE, new ContactRule(ALICE, null, GONE));
        InboxPreferences preferences = InboxPreferences.DEFAULT.withRoute(InboxCategory.MESSAGE, GONE);
        assertEquals(MailFolder.INBOX, InboxMethods.folderOf(entry, null, preferences, rules, List.of(), FOLDERS));
        assertEquals(KEPT, InboxMethods.folderOf(entry, null, InboxPreferences.DEFAULT.withRoute(InboxCategory.MESSAGE, KEPT), rules, List.of(), FOLDERS));
    }
}
