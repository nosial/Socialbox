package net.nosial.socialbox.server.integration.board;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.objects.ResolvedLink;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.files.FileReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

@Servers(home = {FunctionSet.BOARDS, FunctionSet.CHATS})
public class PublicLinksTest extends ChatTestSupport
{
    @TempDir
    Path directory;

    @Test
    public void testPublicLinks() throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        BoardAddress board = alice.client().boards().create(uniqueName("links"), BoardSettings.community("Links", null)).board();
        BoardItemView post = alice.client().boards().post(board, "Linked", "Read me", List.of());
        Hotlink link = Hotlink.parse(board + "#" + post.item().itemUuid());

        ResolvedLink resolved = bob.client().links().resolve(link.toString());
        assertNotNull(resolved);
        assertEquals(link, resolved.link());
        assertEquals("Linked", resolved.post().content().title());
        assertNull(resolved.message());
        assertNull(bob.client().links().resolve(Hotlink.item(board, UUID.randomUUID())));

        ChatAddress chat = alice.client().chats().create(uniqueName("linked"), ChatSettings.group("Linked", null)).chat();
        ChatMessage hello = alice.client().chats().send(chat, ChatContent.text("Linked message"), null);
        Hotlink chatLink = Hotlink.item(chat, hello.messageUuid());
        assertError(StandardError.FORBIDDEN, () -> bob.client().links().resolve(chatLink));
        bob.client().chats().join(chat);
        assertEquals("Linked message", bob.client().links().resolve(chatLink).message().content().text());

        alice.client().chats().deleteMessage(chat, hello.messageUuid());
        assertNull(bob.client().links().resolve(chatLink));
        alice.client().boards().deleteItem(board, post);
        assertNull(bob.client().links().resolve(link));
    }

    @Test
    public void testAccountSpaceAndFileLinks() throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        assertEquals(alice.address(), bob.client().links().resolve(alice.address().toString()).peer().address());

        BoardAddress board = alice.client().boards().create(uniqueName("files"), BoardSettings.community("Files", null)).board();
        assertEquals("Files", bob.client().links().resolve(Hotlink.of(board)).board().settings().title());
        ChatAddress chat = alice.client().chats().create(uniqueName("room"), ChatSettings.group("Room", null)).chat();
        assertEquals("Room", bob.client().links().resolve(Hotlink.of(chat)).chat().settings().title());

        Path picture = this.directory.resolve("diagram.png");
        Files.write(picture, Cryptography.randomBytes(5000));
        BoardItemView post = alice.client().boards().post(board, "With a file", null, List.of(picture));
        FileReference media = post.content().media().getFirst();
        Hotlink fileLink = media.hotlink();
        assertEquals(board + "/" + media.fileUuid(), fileLink.toString());
        ResolvedLink file = bob.client().links().resolve(fileLink.toString());
        assertNotNull(file);
        assertEquals(media.fileUuid(), file.file().fileUuid());
        assertEquals(post.item().itemUuid(), file.post().item().itemUuid());
        assertEquals(5000, bob.client().files().downloadBytes(file.file()).length);

        assertNull(bob.client().links().resolve(Hotlink.file(alice.address(), media.fileUuid())));
        assertError(StandardError.NOT_FOUND, () -> bob.client().links().resolve(Hotlink.file(board, UUID.randomUUID())));
    }
}
