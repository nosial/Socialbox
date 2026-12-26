package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotKey;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SocialboxBotTest
{
    @Test
    public void testCommands()
    {
        try(SocialboxBot bot = SocialboxBot.builder(new BotKey(PeerAddress.parse("echobot@coffee.com"), null, null, null, null, 0)).build())
        {
            for(String text : new String[]{"/ping a &lt; b", "/ping:echobot@coffee.com a &lt; b", "<command>/ping</command> a &lt; b",
                    "<command bot=\"echobot@coffee.com\">/ping</command> a &lt; b", "<p><command>/ping:echobot@coffee.com</command> a &lt; <b>b</b></p>"})
            {
                SocialboxBot.Command command = SocialboxBot.Command.parse(bot, text, null, null);
                assertEquals("ping", command.name(), text);
                assertEquals("a &lt; b", command.arguments(), text);
                assertFalse(SocialboxBot.Command.isForAnotherBot(bot, text), text);
            }

            for(String text : new String[]{"/ping:otherbot@coffee.com", "<command bot=\"otherbot@coffee.com\">/ping</command> a"})
            {
                assertNull(SocialboxBot.Command.parse(bot, text, null, null), text);
                assertTrue(SocialboxBot.Command.isForAnotherBot(bot, text), text);
            }

            for(String text : new String[]{null, "", "ping", "<b>Hi</b>", "<b>Try</b> <command>/ping</command>"})
            {
                assertNull(SocialboxBot.Command.parse(bot, text, null, null), text);
                assertFalse(SocialboxBot.Command.isForAnotherBot(bot, text), text);
            }
        }
    }
}
