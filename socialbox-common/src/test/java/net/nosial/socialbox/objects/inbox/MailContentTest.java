package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.inbox.Importance;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MailContentTest
{
    private static final PeerAddress DESK = PeerAddress.parse("desk@coffee.com");

    @Test
    public void testAMalformedReplyToIsIgnored()
    {
        assertEquals(List.of(DESK), new MailContent("Hi", List.of(DESK), false).replyTargets());
        assertTrue(new MailContent("Hi", List.of(PeerAddress.host("coffee.com")), false).replyTargets().isEmpty());
        assertTrue(new MailContent("Hi", Arrays.asList(DESK, null), false).replyTargets().isEmpty());

        List<PeerAddress> many = new ArrayList<>();
        for(int i = 0; i <= MailContent.MAX_REPLY_TO; i++)
        {
            many.add(PeerAddress.parse("desk" + i + "@coffee.com"));
        }

        assertTrue(new MailContent("Hi", many, false).replyTargets().isEmpty());
        assertEquals(MailContent.MAX_REPLY_TO, new MailContent("Hi", many.subList(0, MailContent.MAX_REPLY_TO), false).replyTargets().size());
    }

    @Test
    public void testReceiptShape()
    {
        assertTrue(new ReadReceipt(Uuids.generate(), 1).isWellFormed());
        assertFalse(new ReadReceipt(Uuids.generate(), 0).isWellFormed());
        assertFalse(new ReadReceipt(null, 1).isWellFormed());
    }

    @Test
    public void testImportanceTravelsInTheSummary()
    {
        UUID id = Uuids.generate();
        MessageSummary high = new MessageSummary(InboxMessageType.MAIL, DESK, "Hi", 5, null, 0, id, id, null, null, Importance.HIGH);
        assertEquals(Importance.HIGH, Capnp.decode(Capnp.encode(high), MessageSummary.class, 1 << 20).importance());
        MessageSummary plain = new MessageSummary(InboxMessageType.RECEIPT, DESK, null, 5, null, 0, id, id, null, null);
        MessageSummary back = Capnp.decode(Capnp.encode(plain), MessageSummary.class, 1 << 20);
        assertNull(back.importance());
        assertEquals(InboxMessageType.RECEIPT, back.type());

        assertEquals(Importance.UNKNOWN, Codec.convert(Map.of("importance", "urgent"), MessageSummary.class).importance());
    }

    @Test
    public void testHostsSignNoReceipt()
    {
        byte[] hash = Cryptography.hash(new byte[0]);
        for(InboxCategory category : InboxCategory.values())
        {
            InboxStamp stamp = new InboxStamp(PeerAddress.host("coffee.com"), PeerAddress.parse("bob@teapot.com"), Uuids.generate(), Uuids.generate(), category, hash, hash,
                    5, null, null, null);
            boolean allowed = category == InboxCategory.NOTIFICATION || category == InboxCategory.INVITATION || category == InboxCategory.ALERT;
            assertEquals(allowed, stamp.isWellFormed(), category.getName());
        }
    }
}
