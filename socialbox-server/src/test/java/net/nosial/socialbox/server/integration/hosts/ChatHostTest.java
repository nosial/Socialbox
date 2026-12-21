package net.nosial.socialbox.server.integration.hosts;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ChatHostTest extends ChatTestSupport
{
    @Test
    public void testPublicChat()
    {
        TestUser owner = this.register("owner", TestServers.COFFEE);
        TestUser john = this.register("john", TestServers.MILK);
        TestUser local = this.register("local", TestServers.SUGAR);
        ChatAddress chat = new ChatAddress(uniqueName("sugar"), TestServers.SUGAR);
        assertEquals(owner.address(), owner.client().chats().create(chat, ChatSettings.group("Sugar", null)).owner());

        for(TestUser member : List.of(john, local))
        {
            member.client().chats().join(chat);
            member.client().chats().send(chat, ChatContent.text("From " + member.address().domain()), null);
        }

        for(TestUser reader : List.of(owner, john, local))
        {
            List<ChatMessageView> history = written(reader.client().chats().listHistory(chat, null, 10));
            assertEquals(Set.of("From milk.com", "From sugar.com"), messageTexts(history));
            assertTrue(history.stream().allMatch(view -> reader.client().chats().verify(view)));
        }

        owner.client().chats().removeMember(chat, john.address(), true);
        assertError(StandardError.FORBIDDEN, () -> john.client().chats().send(chat, ChatContent.text("Still here"), null));
        assertThrows(SocialboxException.class, () -> local.client().chats().removeMember(chat, owner.address(), true));
    }

    @Test
    public void testPrivateChatIsUnreadableToItsHost()
    {
        TestUser owner = this.register("owner", TestServers.COFFEE);
        TestUser john = this.register("john", TestServers.TEAPOT);
        ChatAddress chat = owner.client().chats().createPrivate(TestServers.SUGAR, ChatSettings.privateGroup("Secret", null));
        owner.client().chats().invite(chat, john.address());
        john.client().chats().acceptInvite(this.awaitMessage(john, InboxMessageType.CHAT_INVITE));
        john.client().chats().send(chat, ChatContent.text("Only members read this"), null);
        assertEquals(Set.of("Only members read this"), messageTexts(owner.client().chats().readPrivate(chat).messages()));

        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.SUGAR));
        assertError(StandardError.NOT_FOUND, () -> keeper.chats().resolve(chat));
        assertThrows(SocialboxException.class, () -> keeper.call(StandardMethod.SPACES_GET_RECORDS, Map.of("space", chat.toString()), Object.class));

        owner.client().chats().removeMember(chat, john.address(), false);
        assertError(StandardError.ACCESS_INVALID, () -> john.client().chats().readPrivate(chat));
    }

    @Test
    public void testNoMailAndNoBoards()
    {
        TestUser local = this.register("local", TestServers.SUGAR);
        TestUser alice = this.register("alice", TestServers.COFFEE);
        assertError(StandardError.RPC_METHOD_NOT_FOUND, () -> local.client().inbox().getSettings());
        assertError(StandardError.RPC_METHOD_NOT_FOUND, () -> local.client().boards().create(uniqueName("nowhere"), BoardSettings.community("Nowhere", null)));
        assertThrows(SocialboxException.class, () -> alice.client().boards().create(new BoardAddress(uniqueName("nowhere"), TestServers.SUGAR),
                BoardSettings.community("Nowhere", null)));
        assertTrue(local.client().ping());
    }
}
