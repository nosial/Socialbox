package net.nosial.socialbox.client.integration.history;

import net.nosial.socialbox.client.enums.PortableStatus;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.portable.AuthorProof;
import net.nosial.socialbox.objects.portable.ChatFileInterface;
import net.nosial.socialbox.objects.portable.PortableFileInterface;
import net.nosial.socialbox.objects.portable.PostFileInterface;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

@Servers(home = {FunctionSet.BOARDS, FunctionSet.CHATS})
public class ArchiveTest extends SocialboxTestCase
{
    @Test
    public void testPortableFiles()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        BoardAddress board = alice.client().boards().create(uniqueName("archive"), BoardSettings.community("Archive", null)).board();
        BoardItemView post = alice.client().boards().post(board, "Worth keeping", "Saved as a file", List.of());
        bob.client().boards().comment(board, post, "Me too");
        PostFileInterface postFile = alice.client().archive().post(board, post.item().itemUuid(), null, false);
        PostFileInterface readPost = assertInstanceOf(PostFileInterface.class, PortableFileInterface.read(postFile.toBytes("pass"), "pass"));
        assertEquals(2, readPost.items().size());
        assertEquals(2, readPost.authors().size());

        ChatAddress chat = alice.client().chats().create(uniqueName("files"), ChatSettings.group("Files", null)).chat();
        ChatMessage message = alice.client().chats().send(chat, ChatContent.text("Keep this line"), null);
        ChatFileInterface chatFile = alice.client().archive().chat(chat, List.of(message.messageUuid()), false);
        ChatFileInterface readChat = assertInstanceOf(ChatFileInterface.class, PortableFileInterface.read(chatFile.toBytes(null), null));
        assertEquals("Keep this line", ChatFileInterface.contentOf(readChat.messages().getFirst()).text());
    }

    @Test
    public void testRevokedSessionIsFoundOnline()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser reader = this.register("reader", this.remote);
        SocialboxClient phone = this.signIn(alice.identity());
        BoardAddress board = phone.boards().create(uniqueName("revoked"), BoardSettings.community("Revoked", null)).board();
        BoardItemView post = phone.boards().post(board, "From the phone", "Kept", List.of());
        PostFileInterface file = phone.archive().post(board, post.item().itemUuid(), List.of(), false);
        assertEquals(PortableStatus.CONFIRMED, reader.client().archive().check(file));

        alice.client().revokeSession(alice.identity(), phone.getIdentityKeyPair().publicKey(), true);
        PortableFileInterface read = PortableFileInterface.read(file.toBytes(null), null);
        assertTrue(read.check(), "the file carries a log without the revocation");
        assertEquals(PortableStatus.REVOKED, reader.client().archive().check(read));
    }

    @Test
    public void testTamperedArchivesAreRefused()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        BoardAddress board = alice.client().boards().create(uniqueName("tamper"), BoardSettings.community("Tamper", null)).board();
        BoardItemView post = alice.client().boards().post(board, "Original title", "Original text", List.of());
        bob.client().boards().comment(board, post, "Original comment");
        PostFileInterface file = alice.client().archive().post(board, post.item().itemUuid(), null, false);
        assertTrue(PortableFileInterface.read(file.toBytes(null), null).check());

        byte[] locked = file.toBytes("pass");
        for(int position : new int[]{locked.length / 3, locked.length / 2, locked.length - 1})
        {
            byte[] altered = locked.clone();
            altered[position] ^= 0x01;
            assertFalse(opensAndChecks(altered, "pass"), "a change at byte " + position + " of " + locked.length + " went unnoticed");
        }

        assertFalse(opensAndChecks(Arrays.copyOf(locked, locked.length / 2), "pass"), "truncated");

        for(int index = 0; index < file.items().size(); index++)
        {
            PostFileInterface.Signed signed = file.items().get(index);
            List<PostFileInterface.Signed> items = new ArrayList<>(file.items());
            items.set(index, new PostFileInterface.Signed(flipLast(signed.item()), signed.content(), signed.edit(), signed.editContent()));
            assertFalse(new PostFileInterface(file.board(), file.secret(), items, file.authors(), file.files(), file.exported()).check(), "item " + index);
            if(signed.content() != null)
            {
                items.set(index, new PostFileInterface.Signed(signed.item(), flipLast(signed.content()), signed.edit(), signed.editContent()));
                assertFalse(new PostFileInterface(file.board(), file.secret(), items, file.authors(), file.files(), file.exported()).check(),
                        "content " + index);
            }
        }

        assertFalse(new PostFileInterface(file.board(), file.secret(), file.items(), List.of(), file.files(), file.exported()).check(), "no author proofs");
        List<AuthorProof> swapped = file.authors().stream().map(proof -> new AuthorProof(proof.address(),
                file.authors().stream().filter(other -> !other.address().equals(proof.address())).findFirst().orElseThrow().entries())).toList();
        assertFalse(new PostFileInterface(file.board(), file.secret(), file.items(), swapped, file.files(), file.exported()).check(), "swapped proofs");
    }

    private static boolean opensAndChecks(byte[] bytes, String passphrase)
    {
        try
        {
            return PortableFileInterface.read(bytes, passphrase).check();
        }
        catch(RuntimeException e)
        {
            return false;
        }
    }

    private static byte[] flipLast(byte[] bytes)
    {
        byte[] altered = bytes.clone();
        altered[altered.length - 1] ^= 0x01;
        return altered;
    }
}
