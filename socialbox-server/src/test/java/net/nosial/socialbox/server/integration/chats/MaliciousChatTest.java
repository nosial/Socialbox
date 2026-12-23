package net.nosial.socialbox.server.integration.chats;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.DirectChat;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

@Servers(home = FunctionSet.CHATS)
public class MaliciousChatTest extends ChatTestSupport
{
    @Test
    public void testForgedAuthor()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser mallory = this.register("mallory", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("forged"), ChatSettings.group("Forged", null)).chat();
        mallory.client().chats().join(chat);
        ChatContent content = ChatContent.text("I am alice");
        ChatMessage forged = ChatMessage.create(chat.toString(), alice.address(), ChatMessageType.MESSAGE, null, null, content,
                mallory.client().getIdentityKeyPair());
        assertError(StandardError.INVALID_SIGNATURE, () -> mallory.client().call(StandardMethod.CHATS_SEND, Map.of("chat", chat.toString(), "message",
                forged, "content", ChatMessage.encode(content)), Object.class));
    }

    @Test
    @Servers({FunctionSet.INBOX, FunctionSet.CHATS})
    public void testMalformedEnvelopes()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        DirectChat chat = alice.client().chats().startDirect(bob.address());
        ChatEnvelope unpadded = new ChatEnvelope(chat.chatUuid(), Uuids.generate(), 1, new byte[300], 0);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().call(StandardMethod.CHATS_SEND_DIRECT, Map.of("envelopes",
                List.of(unpadded)), Object.class));
        ChatEnvelope noEpoch = new ChatEnvelope(chat.chatUuid(), Uuids.generate(), 0, new byte[284], 0);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().call(StandardMethod.CHATS_SEND_DIRECT, Map.of("envelopes",
                List.of(noEpoch)), Object.class));
    }

    @Test
    public void testOnlyHostsDeliver()
    {
        TestUser alice = this.register("alice", this.home);
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> alice.client().call(StandardMethod.CHATS_DELIVER, Map.of("deliveries", List.of()),
                Object.class));
    }
}
