package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ChatMentionsTest
{
    @Test
    public void testOnlyAccounts()
    {
        String item = "01a22772-9276-7ded-9c96-e180d30b1f88";
        String text = "Hi @alice@coffee.com and bob@teapot.com, see !technology@coffee.com, #lounge@teapot.com#" + item + ", alice@coffee.com/" + item +
                ", host@coffee.com and https://coffee.com/?to=carol@coffee.com";
        assertEquals(List.of(new PeerAddress("alice", "coffee.com"), new PeerAddress("bob", "teapot.com")), ChatMentions.find(text));
    }

    @Test
    public void testNothingToFind()
    {
        assertTrue(ChatMentions.find(null).isEmpty());
        assertTrue(ChatMentions.find("").isEmpty());
        assertTrue(ChatMentions.find("@ @@ a@ @b.com no-at-all.com").isEmpty());
        assertNull(ChatMentions.withMentions(null));
        ChatContent reaction = ChatContent.reaction("+1");
        assertSame(reaction, ChatMentions.withMentions(reaction));
        ChatContent plain = new ChatContent("no mentions here", null, null, null, null, null, 0, null);
        assertSame(plain, ChatMentions.withMentions(plain));
    }

    @Test
    public void testEachOnceInOrder()
    {
        String text = "carol@milk.com then alice@coffee.com then carol@milk.com again";
        assertEquals(List.of(new PeerAddress("carol", "milk.com"), new PeerAddress("alice", "coffee.com")), ChatMentions.find(text));

        PeerAddress explicit = new PeerAddress("alice", "coffee.com");
        ChatContent content = new ChatContent(text, List.of(explicit), null, null, null, null, 0, null);
        assertEquals(List.of(explicit, new PeerAddress("carol", "milk.com")), ChatMentions.withMentions(content).mentions());
    }

    /**
     * A message names at most CHATS_MAX_MENTIONS accounts, however many its text holds.
     */
    @Test
    public void testMentionLimit()
    {
        int limit = (int) ProtocolConstant.CHATS_MAX_MENTIONS.getValue();
        List<String> names = new ArrayList<>();
        for(int i = 0; i < limit + 50; i++)
        {
            names.add("user" + i + "@coffee.com");
        }

        ChatContent content = new ChatContent(String.join(" ", names), null, null, null, null, null, 0, null);
        List<PeerAddress> mentions = ChatMentions.withMentions(content).mentions();
        assertEquals(limit, mentions.size());
        assertEquals(new PeerAddress("user0", "coffee.com"), mentions.getFirst());
        assertEquals(new PeerAddress("user" + (limit - 1), "coffee.com"), mentions.getLast());
    }
}
