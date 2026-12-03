package net.nosial.socialbox.client.integration.history;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.portable.ChatFileInterface;
import net.nosial.socialbox.objects.portable.PortableFileInterface;
import net.nosial.socialbox.objects.portable.PostFileInterface;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * What devices keep: portable files as the device's own copy, and sync records written again after a delete.
 */
public class PortableFilesTestInterface extends SocialboxTestCase
{

    /**
     * Posts and chat messages saved as portable files read back offline.
     */
    @Test
    public void testPortableFiles()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        BoardAddress board = alice.client().boards().create("archive" + System.nanoTime() % 100000, BoardSettings.community("Archive", null)).board();
        BoardItemView post = alice.client().boards().post(board, "Worth keeping", "Saved as a file", List.of());
        bob.client().boards().comment(board, post, "Me too");
        PostFileInterface postFile = alice.client().archive().post(board, post.item().itemUuid(), null, false);
        PostFileInterface readPost = assertInstanceOf(PostFileInterface.class, PortableFileInterface.read(postFile.toBytes("pass"), "pass"));
        assertEquals(2, readPost.items().size());
        assertEquals(2, readPost.authors().size());

        ChatAddress chat = alice.client().chats().createGroup("files" + System.nanoTime() % 100000, ChatSettings.group("Files", null)).chat();
        ChatMessage message = alice.client().chats().send(chat, ChatContent.text("Keep this line"), null);
        ChatFileInterface chatFile = alice.client().archive().chat(chat, List.of(message.messageUuid()), false);
        ChatFileInterface readChat = assertInstanceOf(ChatFileInterface.class, PortableFileInterface.read(chatFile.toBytes(null), null));
        assertEquals("Keep this line", ChatFileInterface.contentOf(readChat.messages().getFirst()).text());
    }

    /**
     * A sync record deleted and written again under the same name does not conflict forever.
     */
    @Test
    public void testRewriteAfterDelete()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        alice.client().sync().put("test.notes", "draft", new byte[]{1});
        alice.client().sync().delete("test.notes", "draft");
        alice.client().sync().put("test.notes", "draft", new byte[]{2});
        SocialboxClient laptop = this.signIn(alice.identity());
        laptop.sync().delete("test.notes", "draft");
        alice.client().sync().invalidate();
        alice.client().sync().put("test.notes", "draft", new byte[]{3});
        assertEquals(3, laptop.sync().getAll("test.notes").get("draft")[0]);
    }
}
