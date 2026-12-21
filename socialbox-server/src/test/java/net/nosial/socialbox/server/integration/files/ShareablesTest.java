package net.nosial.socialbox.server.integration.files;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.inbox.AliasRole;
import net.nosial.socialbox.enums.spaces.SpaceJoin;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.Folder;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.inbox.MessageAlias;
import net.nosial.socialbox.objects.spaces.JoinRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = FunctionSet.CHATS)
public class ShareablesTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testAliases()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        Alias gmail = new Alias("someone@gmail.com", "Someone", "email");
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Bridged", "From elsewhere")
                .withAliases(List.of(new MessageAlias(AliasRole.FROM, gmail))));

        MailboxEntry entry = eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
        OpenedMessage opened = bob.client().inbox().open(entry);
        assertEquals(alice.address(), opened.message().from());
        assertTrue(opened.message().aliases().isEmpty());
    }

    @Test
    public void testFileTrash() throws Exception
    {
        TestUser alice = this.register("alice", this.home, TransportType.HTTP);
        Path source = this.directory.resolve("note.txt");
        Files.writeString(source, "hello");
        Folder folder = alice.client().files().createFolder("Notes", null);
        FileEntry entry = alice.client().files().upload(source, "note.txt", "text/plain", folder.folderUuid());

        alice.client().files().setTrashed(entry, true);
        assertTrue(alice.client().files().listEntries(folder.folderUuid()).isEmpty());
        assertEquals(1, alice.client().files().listTrash().size());
        alice.client().files().setTrashed(alice.client().files().listTrash().getFirst(), false);
        assertEquals(1, alice.client().files().listEntries(folder.folderUuid()).size());

        alice.client().files().deleteFolder(folder);
        assertEquals(1, alice.client().files().emptyTrash());
        assertTrue(alice.client().files().listTrash().isEmpty());
    }

    @Test
    public void testJoinRequests()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.home);
        ChatSettings open = ChatSettings.group("Club", null);
        ChatSettings inviteOnly = new ChatSettings(open.title(), open.description(), open.posting(), SpaceJoin.INVITE, open.files(), open.reactions(),
                open.slowMode(), open.history(), open.listed(), open.remote());
        ChatAddress chat = alice.client().chats().create(uniqueName("club"), inviteOnly).chat();

        bob.client().chats().requestJoin(chat, "Let me in", null);
        carol.client().chats().requestJoin(chat, null, null);
        List<JoinRequest> requests = alice.client().chats().listRequests(chat, 1).items();
        assertEquals(2, requests.size());
        assertEquals("Let me in", requests.stream().filter(request -> request.address().equals(bob.address())).findFirst().orElseThrow().note());
        assertThrows(RuntimeException.class, () -> bob.client().chats().listRequests(chat, 1));

        alice.client().chats().invite(chat, bob.address());
        assertTrue(alice.client().chats().deleteRequest(chat, carol.address()));
        assertTrue(alice.client().chats().listRequests(chat, 1).items().isEmpty());
    }
}
