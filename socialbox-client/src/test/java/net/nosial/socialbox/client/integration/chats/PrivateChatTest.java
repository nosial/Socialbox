package net.nosial.socialbox.client.integration.chats;

import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.chats.PrivateChatView;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = FunctionSet.CHATS, privateSpaces = true)
public class PrivateChatTest extends ChatTestSupport
{
    @Test
    public void testInviteTalkAndRemove()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Secret", null));
        assertTrue(chat.isPrivate());
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));

        ChatMessage hello = alice.client().chats().send(chat, ChatContent.text("Only members read this"), null);
        bob.client().chats().send(chat, ChatContent.text("Indeed"), hello.messageUuid());
        bob.client().chats().react(chat, hello.messageUuid(), "🔒");
        PrivateChatView view = alice.client().chats().readPrivate(chat);
        List<ChatMessageView> written = written(view.messages());
        assertEquals(2, written.size());
        assertEquals(SpaceRole.MEMBER, view.state().roleOf(bob.address()));
        assertEquals(Map.of("🔒", 1L), written.getFirst().reactions());

        // The origin cannot read or even list the chat without the key
        SocialboxClient stranger = this.anonymous(this.home, TransportType.TCP);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> stranger.call(StandardMethod.SPACES_GET_RECORDS, Map.of("space", chat.toString()),
                Object.class));
        assertError(StandardError.NOT_FOUND, () -> alice.client().chats().resolve(chat));

        alice.client().chats().removeMember(chat, bob.address(), false);
        alice.client().chats().send(chat, ChatContent.text("After the rekey"), null);
        assertError(StandardError.ACCESS_INVALID, () -> bob.client().chats().readPrivate(chat));
    }

    @Test
    public void testMembersFromEveryServer()
    {
        int messages = 3;
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = alice.client().chats().createPrivate(TestServers.SUGAR, ChatSettings.privateGroup("Everywhere", null));
        List<TestUser> members = new ArrayList<>(List.of(alice));
        for(String domain : this.servers)
        {
            if(!domain.equals(this.home))
            {
                TestUser member = this.register("member", domain);
                alice.client().chats().invite(chat, member.address());
                member.client().chats().acceptInvite(this.awaitMessage(member, InboxMessageType.CHAT_INVITE));
                members.add(member);
            }
        }

        parallel(members.size(), index ->
        {
            for(int i = 0; i < messages; i++)
            {
                members.get(index).client().chats().send(chat, ChatContent.text(index + ":" + i), null);
            }

            return null;
        });

        parallel(members.size(), index ->
        {
            PrivateChatView view = members.get(index).client().chats().readPrivate(chat);
            assertEquals(members.size() * messages, written(view.messages()).size());
            for(TestUser member : members)
            {
                assertNotEquals(SpaceRole.VISITOR, view.state().roleOf(member.address()));
            }

            return null;
        });
    }

    @Test
    public void testMemberLimit()
    {
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Small", null));
        long max = alice.client().getServer().information().getProperty(ServerProperty.MAX_PRIVATE_MEMBERS);
        List<TestUser> invited = new ArrayList<>();
        for(int i = 1; i < max; i++)
        {
            TestUser user = this.register("member", this.home);
            alice.client().chats().invite(chat, user.address());
            invited.add(user);
        }

        TestUser late = this.register("late", this.home);
        assertError(StandardError.LIMIT_EXCEEDED, () -> alice.client().chats().invite(chat, late.address()));
        alice.client().chats().withdrawInvite(chat, invited.getFirst().address());
        alice.client().chats().invite(chat, late.address());
    }

    @Test
    public void testMembersCannotPromoteThemselves()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Flat", null));
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        assertVerification(VerificationException.Reason.SPACE_LOG_INVALID, () -> bob.client().chats().setRole(chat, bob.address(), SpaceRole.ADMIN, List.of()));
    }
}
