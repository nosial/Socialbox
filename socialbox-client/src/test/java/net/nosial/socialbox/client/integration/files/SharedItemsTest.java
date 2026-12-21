package net.nosial.socialbox.client.integration.files;

import net.nosial.socialbox.classes.FolderTree;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailFolder;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.inbox.SharedCategory;
import net.nosial.socialbox.enums.shareables.ShareableType;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.Folder;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.contacts.Contact;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.shareables.ContactCard;
import net.nosial.socialbox.objects.shareables.Shareable;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.shareables.SharedLink;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = FunctionSet.CHATS)
public class SharedItemsTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testSharedContactsAndSpaces()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.remote);
        ChatAddress chat = alice.client().chats().create(uniqueName("share"), ChatSettings.group("Shared", null)).chat();

        // Shared things go to Shared; Bob files contacts in a subfolder of his own
        Folder people = bob.client().inbox().createFolder("People", MailFolder.SHARED);
        bob.client().inbox().setSharedRoute(SharedCategory.CONTACTS, people.folderUuid());
        ContactCard card = alice.client().contacts().card(carol.address());
        alice.client().inbox().share(List.of(bob.address()), List.of(Shareable.contact(card)), "Meet Carol");
        alice.client().inbox().share(List.of(bob.address()), List.of(Shareable.link(Hotlink.of(chat), "Shared")), null);

        List<MailboxEntry> contacts = eventually(() ->
        {
            bob.client().inbox().sync();
            return bob.client().inbox().listEntries(people.folderUuid());
        }, entries -> !entries.isEmpty());
        assertEquals(SharedCategory.CONTACTS, contacts.getFirst().summary().shared());
        OpenedMessage opened = bob.client().inbox().open(contacts.getFirst());
        assertEquals(ShareableType.CONTACT, opened.items().getFirst().type());
        Contact accepted = bob.client().contacts().acceptCard(opened.items().getFirst().contact());
        assertEquals(carol.address(), accepted.address());

        // A card with someone else's key does not match carol's log
        ContactCard forged = new ContactCard(carol.address(), SigningKeyPair.generate().publicKey(), card.logSeq(), card.logHash(), "Carol");
        assertVerification(VerificationException.Reason.NOT_GENUINE, () -> bob.client().contacts().acceptCard(forged));

        List<MailboxEntry> spaces = eventually(() ->
        {
            bob.client().inbox().sync();
            return bob.client().inbox().listEntries(MailFolder.SHARED);
        }, entries -> !entries.isEmpty());
        assertEquals(SharedCategory.LINKS, spaces.getFirst().summary().shared());
        SharedLink link = bob.client().inbox().open(spaces.getFirst()).items().getFirst().link();
        assertEquals(chat, link.hotlink().target());
        assertEquals("Shared", link.title());
        assertEquals("Shared", bob.client().links().resolve(link.hotlink()).chat().settings().title());
    }

    @Test
    public void testNestedFolders()
    {
        TestUser alice = this.register("alice", this.home, TransportType.HTTP);
        Folder files = alice.client().inbox().createFolder("Files", MailFolder.SHARED);
        Folder work = alice.client().inbox().createFolder("Work", files.folderUuid());
        Folder reports = alice.client().inbox().createFolder("Reports", work.folderUuid());
        FolderTree tree = alice.client().inbox().folderTree();
        assertEquals("Shared/Files/Work/Reports", tree.path(reports.folderUuid()));
        assertFalse(tree.canMove(work.folderUuid(), reports.folderUuid()));
        assertThrows(IllegalArgumentException.class, () -> alice.client().inbox().updateFolder(work, "Work", reports.folderUuid()));
        assertThrows(IllegalArgumentException.class, () -> alice.client().inbox().updateFolder(tree.get(MailFolder.SHARED), "Mine", null));

        alice.client().inbox().deleteFolder(work);
        List<Folder> left = alice.client().inbox().listFolders();
        assertTrue(left.stream().noneMatch(folder -> folder.folderUuid().equals(reports.folderUuid())));
    }
}
