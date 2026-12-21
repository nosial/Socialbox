package net.nosial.socialbox.client.integration.chats;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.chats.DirectChat;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers({FunctionSet.INBOX, FunctionSet.CHATS})
public class DirectChatClientTest extends ChatTestSupport
{

    @Test
    public void testOneConversationPerPerson()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        DirectChat fromAlice = alice.client().chats().startDirect(bob.address());
        DirectChat fromBob = bob.client().chats().startDirect(alice.address());
        assertTrue(Objects.equals(fromAlice.chatUuid(), alice.client().chats().startDirect(bob.address()).chatUuid()));

        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        alice.client().chats().acceptInvite(this.awaitMessage(alice, InboxMessageType.CHAT_INVITE));
        DirectChat onAlice = eventually(() ->
        {
            alice.client().chats().syncDirect();
            return alice.client().chats().listDirectChatsWith(bob.address());
        }, chats -> chats.size() == 2 && chats.stream().allMatch(chat -> DirectChat.ACTIVE.equals(chat.state()))).isEmpty() ? null :
                alice.client().chats().directWith(bob.address());
        DirectChat onBob = eventually(() ->
        {
            bob.client().chats().syncDirect();
            return bob.client().chats().listDirectChatsWith(alice.address());
        }, chats -> chats.size() == 2 && chats.stream().allMatch(chat -> DirectChat.ACTIVE.equals(chat.state()))).isEmpty() ? null :
                bob.client().chats().directWith(alice.address());
        assertNotNull(onAlice);
        assertTrue(Objects.equals(onAlice.chatUuid(), onBob.chatUuid()));
        assertTrue(Objects.equals(onAlice.chatUuid(), fromAlice.chatUuid()) || Objects.equals(onAlice.chatUuid(), fromBob.chatUuid()));
    }

    @Test
    public void testStartDirectSparesSiblingRegistration()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.remote);
        SocialboxClient phone = this.signIn(alice.identity());

        // The phone registered a chat with Bob but has not written it to sync yet
        UUID young = Uuids.generate();
        phone.call(StandardMethod.CHATS_OPEN_DIRECT, Map.of("chat_uuid", young, "peer", bob.address()), Boolean.class);
        assertError(StandardError.CONFLICT, () -> alice.client().chats().startDirect(bob.address()));
        SocialboxException kept = Assertions.assertThrows(
                SocialboxException.class, () -> phone.call(StandardMethod.CHATS_OPEN_DIRECT, Map.of("chat_uuid",
                        Uuids.generate(), "peer", bob.address()), Boolean.class));
        assertEquals(young.toString(), String.valueOf(kept.getData("chat_uuid")), "The phone's chat still stands");

        // One registered two minutes ago that no device knows is closed and started again
        UUID old = minutesAgo(2);
        phone.call(StandardMethod.CHATS_OPEN_DIRECT, Map.of("chat_uuid", old, "peer", carol.address()), Boolean.class);
        DirectChat started = alice.client().chats().startDirect(carol.address());
        assertTrue(!started.chatUuid().equals(old));
    }
}
