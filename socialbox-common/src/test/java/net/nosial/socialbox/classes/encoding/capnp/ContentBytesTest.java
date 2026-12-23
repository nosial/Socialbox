package net.nosial.socialbox.classes.encoding.capnp;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatForward;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.capnproto.MessageBuilder;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ContentBytesTest
{
    private static final PeerAddress ALICE = PeerAddress.parse("alice@coffee.com");
    private static final int MAX = 1 << 20;

    @Test
    public void testUnknownFieldsKeepTheHash()
    {
        byte[] newer = newerContent("Hello", "From the future");
        ChatContent read = Capnp.decode(newer, ChatContent.class, MAX);
        assertEquals("Hello", read.text());
        assertArrayEquals(newer, ChatMessage.encode(read));

        SigningKeyPair key = SigningKeyPair.generate();
        ChatMessage message = ChatMessage.create(ChatMessage.direct(new UUID(1, 2)), ALICE, ChatMessageType.MESSAGE, null, null, read, key);
        assertTrue(message.matches(newer));

        ChatContent forward = Codec.decode(Encoding.MSGPACK, Codec.encode(Encoding.MSGPACK, wrap(message, read)), ChatContent.class);
        ChatContent wired = Capnp.decode(Capnp.encode(wrap(message, read)), ChatContent.class, MAX);
        for(ChatContent carried : List.of(forward, wired))
        {
            assertTrue(carried.forward().original().matches(ChatMessage.encode(carried.forward().content())));
        }

        assertFalse(message.matches(newerContent("Hello", "From the futurf")));
        assertFalse(message.matches(ChatMessage.encode(ChatContent.text("Hello"))), "Encoding it again loses the newer field");
    }

    @Test
    public void testNestedForwardsAreBounded()
    {
        SigningKeyPair key = SigningKeyPair.generate();
        ChatContent content = ChatContent.text("Hello");
        ChatMessage message = ChatMessage.create(ChatMessage.direct(new UUID(1, 2)), ALICE, ChatMessageType.MESSAGE, null, null, content, key);
        for(int i = 0; i < 40; i++)
        {
            content = wrap(message, content);
        }

        byte[] deep = Capnp.encode(content);
        assertThrows(IllegalArgumentException.class, () -> Capnp.decode(deep, ChatContent.class, MAX));
        assertThrows(IllegalArgumentException.class, () -> Capnp.decodeContent(Cryptography.randomBytes(64), ChatContent.class));
    }

    private static ChatContent wrap(ChatMessage message, ChatContent content)
    {
        return new ChatContent(null, null, null, new ChatForward("Alice", message, content), null, null, 0, null, null);
    }

    private static byte[] newerContent(String text, String unknown)
    {
        StructSchema known = CapnpMapper.structOf(ChatContent.class);
        StructSchema newer = new StructSchema(1, "newer", known.dataWords(), known.pointerCount() + 1, -1);
        MessageBuilder message = new MessageBuilder();
        CapnpStruct.Builder builder = message.initRoot(newer.factory());
        builder.setText(known.fields().get("text"), text);
        builder.setText(FieldSchema.bootstrap("unknown", CapnpType.TEXT, known.pointerCount(), 0, null), unknown);
        return Capnp.pack(message);
    }
}
