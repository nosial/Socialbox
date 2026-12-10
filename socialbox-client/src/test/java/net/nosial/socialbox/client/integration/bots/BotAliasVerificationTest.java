package net.nosial.socialbox.client.integration.bots;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.ChatCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.chats.DirectChatView;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.chats.ChatType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.ChatInvite;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.chats.DirectChatResult;
import net.nosial.socialbox.objects.chats.DirectEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BotAliasVerificationTest extends ChatTestSupport
{
    private static final Alias JOHN = new Alias("john@telegram.org", "John", "telegram");

    @Test
    public void testForgedSealedAliasesAreDropped()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        DirectChat chat = alice.client().chats().startDirect(bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        DirectChat active = eventually(() ->
        {
            alice.client().chats().syncDirect();
            return alice.client().chats().direct(chat.chatUuid()).chat();
        }, current -> DirectChat.ACTIVE.equals(current.state()));

        // Sealed past the client's own rules, straight to the relay
        ChatContent forgedContent = ChatContent.text("As John").withAlias(JOHN);
        ChatMessage forged = ChatMessage.create(ChatMessage.direct(chat.chatUuid()), alice.address(), ChatMessageType.MESSAGE, null, null, forgedContent,
                alice.client().getIdentityKeyPair());
        ChatEnvelope envelope = ChatCryptography.seal(active.current().key(), chat.chatUuid(), active.current().epoch(), new DirectEvent(forged,
                forgedContent));
        alice.client().call(StandardMethod.CHATS_SEND_DIRECT, Map.of("envelopes", List.of(envelope)), DirectChatResult[].class);
        alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("Plain"), null);

        DirectChatView view = eventually(() ->
        {
            bob.client().chats().syncDirect();
            return bob.client().chats().direct(chat.chatUuid());
        }, current -> current.messages().stream().anyMatch(message -> message.content() != null && "Plain".equals(message.content().text())));
        assertTrue(view.messages().stream().noneMatch(message -> message.content() != null && message.content().alias() != null));

        // An invitation to a "bridged" chat from someone who is no bot is void
        ChatInvite invite = new ChatInvite(ChatType.DIRECT, null, Uuids.generate(), ChatCryptography.generateKey(), 1, null, null, null, null,
                SpaceRole.MEMBER, null, alice.address(), JOHN, null);
        alice.client().inbox().send(new MailDraft(InboxMessageType.CHAT_INVITE, List.of(bob.address()), null, null, "Chat", null, null,
                Codec.toMap(invite), null, null, null, null, null));
        OpenedMessage forgedInvite = eventually(() ->
        {
            bob.client().inbox().sync();
            return bob.client().inbox().listEntries().stream().filter(entry -> entry.summary() != null && entry.summary().type() == InboxMessageType.CHAT_INVITE &&
                    alice.address().equals(entry.summary().from())).map(entry -> bob.client().inbox().open(entry)).filter(message ->
                    Objects.equals(invite.chatUuid(), bob.client().chats().readInvite(message) == null ? null : bob.client().chats().readInvite(message).chatUuid()))
                    .findFirst().orElse(null);
        }, Objects::nonNull);
        assertFalse(bob.client().chats().answersItself(forgedInvite));
        assertError(StandardError.FORBIDDEN, () -> bob.client().chats().acceptInvite(forgedInvite));
    }
}
