package net.nosial.socialbox.objects.addresses;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.HotlinkType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Parsing, printing and finding hotlinks (accounts, spaces, items and files) in text.
 */
public class HotlinkTest
{
    private static final UUID ITEM = UUID.fromString("01a22772-9276-7ded-9c96-e180d30b1f88");

    @Test
    public void testRoundTrip()
    {
        Hotlink board = Hotlink.parse("!technology@coffee.com#01a22772-9276-7ded-9c96-e180d30b1f88");
        assertInstanceOf(BoardAddress.class, board.space());
        assertEquals(new BoardAddress("technology", "coffee.com"), board.target());
        assertEquals(ITEM, board.itemUuid());
        assertEquals("!technology@coffee.com#01a22772-9276-7ded-9c96-e180d30b1f88", board.toString());

        Hotlink chat = Hotlink.parse("#lounge@teapot.com#01a22772-9276-7ded-9c96-e180d30b1f88");
        assertInstanceOf(ChatAddress.class, chat.target());
        assertEquals(new ChatAddress("lounge", "teapot.com"), chat.target());
        assertEquals("#lounge@teapot.com#" + ITEM, chat.toString());

        String hex = "ab".repeat(32);
        Hotlink privateChat = Hotlink.parse("#" + hex + "@teapot.com#" + ITEM);
        assertTrue(privateChat.space().isPrivate());
        assertEquals(privateChat, Hotlink.parse(privateChat.toString()));

        // Addresses and UUIDs are case-insensitive; the printed form is the canonical lower case one
        assertEquals(board, Hotlink.parse("!Technology@Coffee.COM#01A22772-9276-7DED-9C96-E180D30B1F88"));
        assertEquals(board, Hotlink.item(new BoardAddress("technology", "coffee.com"), ITEM));
        assertEquals(new BoardAddress("technology", "coffee.com").thread(ITEM), board.toString());
        assertEquals(HotlinkType.ITEM, board.type());
    }

    @Test
    public void testTypes()
    {
        assertEquals(HotlinkType.ACCOUNT, Hotlink.parse("Alice@Coffee.com").type());
        assertEquals(new PeerAddress("alice", "coffee.com"), Hotlink.parse("alice@coffee.com").target());
        assertEquals(HotlinkType.BOARD, Hotlink.parse("!technology@coffee.com").type());
        assertEquals(HotlinkType.CHAT, Hotlink.parse("#lounge@teapot.com").type());

        Hotlink own = Hotlink.parse("alice@coffee.com/" + ITEM);
        assertEquals(HotlinkType.FILE, own.type());
        assertEquals(ITEM, own.fileUuid());
        assertNull(own.space());
        assertEquals("alice@coffee.com/" + ITEM, own.toString());
        assertEquals(own, Hotlink.file(new PeerAddress("alice", "coffee.com"), ITEM));

        Hotlink spaceFile = Hotlink.parse("#lounge@teapot.com/" + ITEM);
        assertEquals(HotlinkType.FILE, spaceFile.type());
        assertEquals(new ChatAddress("lounge", "teapot.com"), spaceFile.space());
        assertEquals(Hotlink.of(new BoardAddress("technology", "coffee.com")), Hotlink.parse("!technology@coffee.com"));
    }

    @Test
    public void testEncoding()
    {
        Hotlink link = Hotlink.parse("#lounge@teapot.com#" + ITEM);
        byte[] encoded = Codec.encode(Encoding.MSGPACK, link);
        assertEquals(link, Codec.decode(Encoding.MSGPACK, encoded, Hotlink.class));
        assertEquals("\"#lounge@teapot.com#" + ITEM + "\"", new String(Codec.encode(Encoding.JSON, link), StandardCharsets.UTF_8));
    }

    @Test
    public void testMalformed()
    {
        for(String value : List.of("", "coffee.com", "technology@coffee.com#" + ITEM,
                "!tech@coffee.com/" + ITEM + "#" + ITEM, "alice@coffee.com/not-a-uuid", "!tech@coffee.com/", "!technology#" + ITEM + "@coffee.com",
                "!technology@coffee.com#not-a-uuid", "!technology@coffee.com#1-2-3-4-5", "!@coffee.com#" + ITEM, "!tech@coffee.com#" + ITEM + "#" + ITEM,
                "#lounge@tea_pot.com#" + ITEM, "!tech@coffee.com#" + ITEM + "x"))
        {
            SocialboxException error = assertThrows(SocialboxException.class, () -> Hotlink.parse(value), value);
            assertEquals(StandardError.INVALID_ADDRESS, error.getError(), value);
            assertNull(Hotlink.tryParse(value), value);
        }

        assertThrows(SocialboxException.class, () -> new Hotlink(null, ITEM, null));
        assertThrows(SocialboxException.class, () -> new Hotlink(new ChatAddress("lounge", "teapot.com"), ITEM, ITEM));
    }

    @Test
    public void testFind()
    {
        UUID other = UUID.fromString("01a22772-9276-7ded-9c96-e180d30b1f89");
        String text = "See !technology@coffee.com#" + ITEM + ", and (#lounge@teapot.com#" + other + ") again !technology@coffee.com#" + ITEM +
                ". Ask @alice@coffee.com or bob@teapot.com. Grab alice@coffee.com/" + other + " on !tech@coffee.com, not x!tech@coffee.com#" + ITEM +
                " nor !tech@coffee.com#" + ITEM + "abc nor https://coffee.com/u/carol@coffee.com nor @!odd@coffee.com.";
        List<Hotlink> links = Hotlink.find(text);
        assertEquals(List.of(Hotlink.parse("!technology@coffee.com#" + ITEM), Hotlink.parse("#lounge@teapot.com#" + other), Hotlink.parse("alice@coffee.com"),
                Hotlink.parse("bob@teapot.com"), Hotlink.parse("alice@coffee.com/" + other), Hotlink.parse("!tech@coffee.com")), links);
        assertTrue(Hotlink.find(null).isEmpty());
        assertTrue(Hotlink.find("nothing here").isEmpty());

        // A mention's span includes its '@'
        Hotlink.Found mention = Hotlink.scan("hi @alice@coffee.com!").getFirst();
        assertEquals(3, mention.offset());
        assertEquals("@alice@coffee.com".length(), mention.length());
    }
}
