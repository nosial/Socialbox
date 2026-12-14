package net.nosial.socialbox.server.integration.board;

import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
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

public class AccessTest extends SocialboxTestCase
{
    @Test
    public void testPublicChatIsReadByParticipants()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        ChatAddress chat = alice.client().chats().create(uniqueName("room"), ChatSettings.group("Room", null)).chat();
        alice.client().chats().send(chat, ChatContent.text("Members only"), null);

        assertError(StandardError.FORBIDDEN, () -> bob.client().chats().listHistory(chat, null, 50));
        bob.client().chats().join(chat);
        assertEquals(1, bob.client().chats().listHistory(chat, null, 50).size());
    }

    @Test
    public void testPublicBoardIsReadByAnyoneButBanned()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        BoardAddress open = alice.client().boards().create(uniqueName("open"), BoardSettings.community("Open", null)).board();
        alice.client().boards().post(open, "Hello", "Anyone reads this", List.of());
        assertEquals(1, bob.client().boards().listPosts(open, BoardSort.NEW, 1).items().size());

        alice.client().boards().ban(open, bob.address(), 0);
        assertError(StandardError.FORBIDDEN, () -> bob.client().boards().listPosts(open, BoardSort.NEW, 1));
        assertError(StandardError.FORBIDDEN, () -> bob.client().boards().getState(open));
    }
}
