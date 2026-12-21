package net.nosial.socialbox.server.integration.board;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatSettings;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import java.util.Map;

@Servers(home = {FunctionSet.BOARDS, FunctionSet.CHATS}, privateSpaces = true)
public class AccessTest extends SocialboxTestCase
{
    @Test
    public void testPublicChatIsReadByParticipants()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().create(uniqueName("room"), ChatSettings.group("Room", null)).chat();
        alice.client().chats().send(chat, ChatContent.text("Members only"), null);

        assertError(StandardError.FORBIDDEN, () -> bob.client().chats().listHistory(chat, null, 50));
        bob.client().chats().join(chat);
        assertEquals(1, bob.client().chats().listHistory(chat, null, 50).stream().filter(message -> !message.isService()).count());
    }

    @Test
    public void testPublicBoardIsReadByAnyoneButBanned()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        BoardAddress open = alice.client().boards().create(uniqueName("open"), BoardSettings.community("Open", null)).board();
        alice.client().boards().post(open, "Hello", "Anyone reads this", List.of());
        assertEquals(1, bob.client().boards().listPosts(open, BoardSort.NEW, 1).items().size());

        alice.client().boards().ban(open, bob.address(), 0);
        assertError(StandardError.FORBIDDEN, () -> bob.client().boards().listPosts(open, BoardSort.NEW, 1));
        assertError(StandardError.FORBIDDEN, () -> bob.client().boards().getState(open));
    }


    @Test
    public void testServerSeesNothing()
    {
        TestUser alice = this.register("alice", this.home);
        BoardAddress board = alice.client().boards().createPrivate(this.home, BoardSettings.community("Hidden", null));
        alice.client().boards().postPrivate(board, "A secret title", "A secret text", List.of());
        SocialboxClient stranger = this.anonymous(this.home, TransportType.TCP);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> stranger.call(StandardMethod.SPACES_GET_RECORDS, Map.of("space", board.toString()),
                Object.class));
        assertError(StandardError.NOT_FOUND, () -> alice.client().boards().resolve(board));
    }
}
