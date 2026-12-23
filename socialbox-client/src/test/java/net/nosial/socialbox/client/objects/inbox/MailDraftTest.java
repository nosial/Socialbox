package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.inbox.AliasRole;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.MailContent;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageAlias;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MailDraftTest
{
    private static final PeerAddress BOB = PeerAddress.parse("bob@teapot.com");
    private static final PeerAddress BRIDGE = PeerAddress.parse("emailbot@coffee.com");
    private static final Alias GMAIL = new Alias("alice@gmail.com", "Alice", "email");

    private static Message mail(PeerAddress from, MailContent content, List<MessageAlias> aliases)
    {
        UUID id = UUID.randomUUID();
        return new Message(InboxMessageType.MAIL, id, id, from, List.of(BOB), List.of(), List.of(), "Hello", 1, null, List.of(), Codec.toMap(content), List.of(), aliases);
    }

    @Test
    public void testAReplyThroughABridgeNamesTheOutsideSender()
    {
        MailDraft reply = MailDraft.replyTo(mail(BRIDGE, new MailContent("Hi"), List.of(new MessageAlias(AliasRole.FROM, GMAIL))), BOB, false, "RE: ", "Hello back");
        assertEquals(List.of(BRIDGE), reply.to());
        assertEquals(List.of(new MessageAlias(AliasRole.TO, GMAIL)), reply.aliases());
    }

    @Test
    public void testAReplyGoesToReplyTo()
    {
        PeerAddress desk = PeerAddress.parse("desk@coffee.com");
        PeerAddress alice = PeerAddress.parse("alice@coffee.com");
        assertEquals(List.of(desk), MailDraft.replyTo(mail(alice, new MailContent("Hi", List.of(desk), false), List.of()), BOB, false, null, null).to());

        // A malformed Reply-To is ignored, so the reply goes to the sender
        assertEquals(List.of(alice), MailDraft.replyTo(mail(alice, new MailContent("Hi", List.of(PeerAddress.host("coffee.com")), false), List.of()), BOB, false, null,
                null).to());
    }

    @Test
    public void testAReplyNeverGoesBackToTheReplier()
    {
        PeerAddress desk = PeerAddress.parse("desk@coffee.com");
        Message original = mail(BRIDGE, new MailContent("Hi", List.of(BOB, desk, desk), false), List.of(new MessageAlias(AliasRole.FROM, GMAIL)));
        MailDraft reply = MailDraft.replyTo(original, BOB, false, null, null);
        assertEquals(List.of(desk), reply.to());

        assertTrue(reply.aliases().isEmpty());

        assertEquals(List.of(BRIDGE), MailDraft.replyTo(mail(BRIDGE, new MailContent("Hi", List.of(BOB), false), List.of()), BOB, false, null, null).to());
    }

    @Test
    public void testOlderRecordsStillDecode()
    {
        MailContent content = Codec.convert(Map.of("text", "Old"), MailContent.class);
        assertEquals("Old", content.text());
        assertTrue(content.replyTo().isEmpty());
        assertFalse(content.readReceipt());

        byte[] old = Codec.encode(Encoding.MSGPACK, Map.of("type", "inbox.mail", "to", List.of("bob@teapot.com"), "subject", "Draft"));
        MailDraft draft = Codec.decode(Encoding.MSGPACK, old, MailDraft.class);
        assertEquals("Draft", draft.subject());
        assertTrue(draft.replyTo().isEmpty());
        assertFalse(draft.readReceipt());
    }
}
