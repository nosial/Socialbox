package net.nosial.socialbox.client.integration.chats;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.DirectChat;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
    public void testRekeysReachEveryDeviceAndFollowARevocation()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        SocialboxClient phone = this.signIn(alice.identity());
        SocialboxClient stolen = this.signIn(alice.identity());
        UUID chat = alice.client().chats().startDirect(bob.address()).chatUuid();
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        eventually(() ->
        {
            alice.client().chats().syncDirect();
            return find(alice.client(), chat);
        }, kept -> kept != null && DirectChat.ACTIVE.equals(kept.state()));

        alice.client().chats().rekeyDirect(chat);
        bob.client().chats().rekeyDirect(chat);
        this.awaitSameKey(chat, 2, 2, alice.client(), phone, bob.client());

        alice.client().revokeSession(alice.identity(), stolen.getIdentityKeyPair().publicKey());
        this.awaitSameKey(chat, 3, 1, alice.client(), phone, bob.client());
        bob.client().chats().sendDirect(chat, ChatContent.text("After"), null);
        eventually(() -> phone.chats().syncDirect(), messages -> messages.stream().anyMatch(message -> message.author().equals(bob.address()) &&
                message.type() == ChatMessageType.MESSAGE));
    }

    private static DirectChat find(SocialboxClient device, UUID chat)
    {
        return device.chats().listDirectChats().stream().filter(kept -> kept.chatUuid().equals(chat)).findFirst().orElse(null);
    }

    private void awaitSameKey(UUID chat, long epoch, int keys, SocialboxClient... devices)
    {
        eventually(() -> Arrays.stream(devices).map(device ->
        {
            device.chats().syncDirect();
            return find(device, chat);
        }).toList(), chats -> chats.stream().allMatch(kept -> kept != null && kept.current().epoch() == epoch && kept.candidates(epoch).size() == keys &&
                Arrays.equals(kept.current().key(), chats.getFirst().current().key())));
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

        UUID old = minutesAgo(2);
        phone.call(StandardMethod.CHATS_OPEN_DIRECT, Map.of("chat_uuid", old, "peer", carol.address()), Boolean.class);
        DirectChat started = alice.client().chats().startDirect(carol.address());
        assertTrue(!started.chatUuid().equals(old));
    }

    @Test
    public void testTwoDevicesOfOneAccountRekeyAtOnce()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        SocialboxClient phone = this.signIn(alice.identity());
        UUID chat = this.openChat(alice, bob);

        parallel(2, i -> (i == 0 ? alice.client() : phone).chats().rekeyDirect(chat));
        long epoch = this.awaitAgreement(chat, alice.client(), phone, bob.client());
        assertTrue(epoch >= 2, "A rekey moved the chat on");

        UUID fromPhone = phone.chats().sendDirect(chat, ChatContent.text("From the phone"), null).messageUuid();
        UUID fromBob = bob.client().chats().sendDirect(chat, ChatContent.text("From Bob"), null).messageUuid();
        this.awaitMessages(Set.of(fromPhone), bob.client());
        this.awaitMessages(Set.of(fromBob), alice.client(), phone);
    }

    @Test
    public void testOfflineDeviceThroughRekeysAndANewGeneration()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        SocialboxClient phone = this.signIn(alice.identity());
        SocialboxClient spare = this.signIn(alice.identity());
        UUID chat = this.openChat(alice, bob);
        alice.client().rotateRootSecret(List.of());
        this.awaitAgreement(chat, alice.client(), phone, bob.client());

        SessionFile offline = phone.exportSession(true);
        phone.close();

        Set<UUID> sent = new HashSet<>();
        alice.client().revokeSession(alice.identity(), spare.getIdentityKeyPair().publicKey());
        this.awaitAgreement(chat, alice.client(), bob.client());
        sent.add(bob.client().chats().sendDirect(chat, ChatContent.text("After the revocation"), null).messageUuid());
        for(int i = 0; i < 2; i++)
        {
            alice.client().chats().rekeyDirect(chat);
            this.awaitAgreement(chat, alice.client(), bob.client());
            sent.add(bob.client().chats().sendDirect(chat, ChatContent.text("Epoch " + i), null).messageUuid());
        }

        SocialboxClient returned = this.track(SocialboxClient.restore(offline, null));
        this.awaitMessages(sent, returned);
        this.awaitAgreement(chat, alice.client(), returned, bob.client());
    }

    @Test
    public void testEventsInReverse()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        UUID chat = this.openChat(alice, bob);
        SocialboxClient reversed = this.malicious(bob.identity(), "events-reverse");
        this.awaitAgreement(chat, alice.client(), bob.client(), reversed);

        Set<UUID> sent = new HashSet<>();
        sent.add(alice.client().chats().sendDirect(chat, ChatContent.text("One"), null).messageUuid());
        alice.client().chats().rekeyDirect(chat);
        sent.add(alice.client().chats().sendDirect(chat, ChatContent.text("Two"), null).messageUuid());
        sent.add(alice.client().chats().sendDirect(chat, ChatContent.text("Three"), null).messageUuid());

        this.awaitMessages(sent, reversed);
        this.awaitAgreement(chat, alice.client(), bob.client(), reversed);
    }

    private UUID openChat(TestUser alice, TestUser bob)
    {
        UUID chat = alice.client().chats().startDirect(bob.address()).chatUuid();
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        eventually(() ->
        {
            alice.client().chats().syncDirect();
            return find(alice.client(), chat);
        }, kept -> kept != null && DirectChat.ACTIVE.equals(kept.state()));
        return chat;
    }

    private long awaitAgreement(UUID chat, SocialboxClient... devices)
    {
        return eventually(() -> Arrays.stream(devices).map(device ->
        {
            device.chats().syncDirect();
            return find(device, chat);
        }).toList(), chats -> chats.stream().allMatch(kept -> kept != null && kept.current() != null &&
                kept.current().epoch() == chats.getFirst().current().epoch() && Arrays.equals(kept.current().key(), chats.getFirst().current().key())))
                .getFirst().current().epoch();
    }

    private void awaitMessages(Set<UUID> messages, SocialboxClient... devices)
    {
        for(SocialboxClient device : devices)
        {
            List<ChatMessage> applied = new ArrayList<>();
            eventually(() ->
            {
                applied.addAll(device.chats().syncDirect());
                return applied.stream().map(ChatMessage::messageUuid).toList();
            }, seen -> seen.containsAll(messages));
        }
    }
}
