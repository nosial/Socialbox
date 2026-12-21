package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.enums.RateClass;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RateLimiterTest
{
    @Test
    public void testBudget()
    {
        String key = "test/" + UUID.randomUUID();
        for(int i = 0; i < 5; i++)
        {
            RateLimiter.acquire(key, 5, 60);
        }

        SocialboxException limited = assertThrows(SocialboxException.class, () -> RateLimiter.acquire(key, 5, 60));
        assertEquals(StandardError.RATE_LIMITED, limited.getError());
        assertTrue(limited.getData() instanceof Map<?, ?> data && ((Number) data.get("retry_after")).longValue() >= 1);
    }

    @Test
    public void testCost()
    {
        String key = "fanout/" + UUID.randomUUID();
        RateLimiter.acquire(key, 100, 60, 60);
        RateLimiter.acquire(key, 100, 60, 40);
        assertThrows(SocialboxException.class, () -> RateLimiter.acquire(key, 100, 60, 1));
    }

    @Test
    public void testClasses()
    {
        for(String read : new String[]{"ping", "accountsGetSelf", "peersResolveMany", "inboxList", "inboxGet", "chatsListHistory", "boardsListPosts", "updatesPoll",
                "updatesSet", "filesOpen", "picturesGet", "syncGet", "chatsAck"})
        {
            assertEquals(RateClass.READ, RateClass.of(read, false), read);
        }

        for(String write : new String[]{"inboxSend", "syncPut", "chatsSend", "boardsCreate", "filesCreate", "settingsSetPassword", "accountsAppendLog",
                "botsCreate", "chatsOpenDirect"})
        {
            assertEquals(RateClass.WRITE, RateClass.of(write, false), write);
        }
    }
}
