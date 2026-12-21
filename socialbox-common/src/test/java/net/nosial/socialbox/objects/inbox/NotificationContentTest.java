package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.enums.spaces.SpaceRole;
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
                NotificationDetails.role(SpaceRole.ADMIN));
        assertTrue(content.isWellFormed());
        assertFalse(with(NotificationAction.open("reply", null)).isWellFormed());
        assertTrue(with(NotificationAction.open("reply", "Reply")).isWellFormed());
    }

    private static NotificationContent with(NotificationAction action)
    {
        return new NotificationContent(NotificationCategory.CHAT_ROLE.getName(), null, null, 1, null, true, List.of(action), null);
    }
}
