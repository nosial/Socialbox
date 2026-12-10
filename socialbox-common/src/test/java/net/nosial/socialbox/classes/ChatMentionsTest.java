package net.nosial.socialbox.classes;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
