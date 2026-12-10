package net.nosial.socialbox.client.integration.bots;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.chats.ChatSettings;
import org.junit.jupiter.api.Test;

import java.util.List;

public class BotSpacesTest extends SocialboxTestCase
{
    @Test
    public void testBotClientCreatesNoSpaces()
    {
        TestUser owner = this.register("owner", TestServers.COFFEE);
        BotCreated created = owner.client().bots().create("maker" + Long.toString(System.nanoTime() % 1_000_000_000L, 36) + "bot", null);
        owner.client().bots().update(created.bot().address(), List.of(BotFeature.GROUPS, BotFeature.BOARDS));
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());

        assertError(StandardError.FORBIDDEN, () -> bot.chats().createPrivate(TestServers.COFFEE, ChatSettings.group("Bots", null)));
        assertError(StandardError.FORBIDDEN, () -> bot.boards().createPrivate(TestServers.COFFEE, BoardSettings.community("Bots", null)));
        assertError(StandardError.FORBIDDEN, () -> bot.chats().create("botgroup" + System.nanoTime() % 100000, ChatSettings.group("Bots", null)));
        assertError(StandardError.FORBIDDEN, () -> bot.boards().create("botboard" + System.nanoTime() % 100000, BoardSettings.community("Bots", null)));
    }
}
