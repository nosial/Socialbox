package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class NotificationContentTest
{
    @Test
    public void testWhatNeedsNoWords()
    {
        NotificationContent content = new NotificationContent(NotificationCategory.CHAT_ROLE.getName(), null, null, 1, null, true, List.of(NotificationAction.open()),
                NotificationDetails.role(SpaceRole.ADMIN), null);
        assertTrue(content.isWellFormed());
        assertFalse(with(NotificationAction.open("reply", null)).isWellFormed());
        assertTrue(with(NotificationAction.open("reply", "Reply")).isWellFormed());
    }

    private static NotificationContent with(NotificationAction action)
    {
        return new NotificationContent(NotificationCategory.CHAT_ROLE.getName(), null, null, 1, null, true, List.of(action), null, null);
    }

    private static boolean mayCome(String category, Hotlink link, String sender)
    {
        return new NotificationContent(category, null, null, 1, link, true, List.of()).mayComeFrom(PeerAddress.parse(sender), PeerAddress.parse("bob@coffee.com"));
    }

    @Test
    public void testWhoMaySendWhat()
    {
        Hotlink board = Hotlink.of(BoardAddress.parse("!tech@coffee.com"));
        assertTrue(mayCome("boards.reply", board, "host@coffee.com"));
        assertFalse(mayCome("boards.reply", board, "host@teapot.com"));
        assertFalse(mayCome("boards.reply", board, "mallory@coffee.com"));
        assertFalse(mayCome("chats.mention", null, "host@coffee.com"));

        assertTrue(mayCome("account.erase", null, "host@coffee.com"));
        assertFalse(mayCome("account.erase", null, "host@teapot.com"));
        assertFalse(mayCome("account.newer", null, "host@teapot.com"));
        assertTrue(mayCome("reports.received", Hotlink.of(PeerAddress.parse("mallory@teapot.com")), "host@coffee.com"));

        PeerAddress bot = PeerAddress.parse("news.bot@coffee.com");
        assertTrue(mayCome("news.daily", null, bot.toString()));
        assertFalse(mayCome("boards.reply", board, bot.toString()));
        assertFalse(NotificationCategory.ACCOUNT_ERASE.isUnsubscribable());
        assertFalse(NotificationCategory.ACCOUNT_RECOVERY.isUnsubscribable());
    }
}
