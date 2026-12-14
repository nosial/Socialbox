package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.bots.BotFeature;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BotPolicyTest
{
    private static final Set<StandardMethod> DECIDED_PER_CALL = EnumSet.of(StandardMethod.INBOX_SEND, StandardMethod.CHATS_SIGNAL);

    @Test
    public void testEveryGatedMethodNeedsAFeature()
    {
        Set<FunctionSet> gated = EnumSet.of(FunctionSet.INBOX, FunctionSet.FILES, FunctionSet.BOARDS, FunctionSet.CHATS, FunctionSet.PROXY, FunctionSet.P2P);
        for(StandardMethod method : StandardMethod.values())
        {
            BotFeature feature = BotPolicy.featureOf(method);
            if(DECIDED_PER_CALL.contains(method) || !gated.contains(method.getFunctionSet()))
            {
                assertNull(feature, method.getName());
                continue;
            }

            assertNotNull(feature, method.getName());
            assertTrue(feature != BotFeature.UNKNOWN && feature != BotFeature.ADMIN && feature != BotFeature.ALIASES, method.getName());
        }
    }

    @Test
    public void testFeaturesPerSet()
    {
        assertEquals(BotFeature.INBOX, BotPolicy.featureOf(StandardMethod.INBOX_LIST));
        assertEquals(BotFeature.FILES, BotPolicy.featureOf(StandardMethod.FILES_CREATE));
        assertEquals(BotFeature.BOARDS, BotPolicy.featureOf(StandardMethod.BOARDS_APPEND));
        assertEquals(BotFeature.GROUPS, BotPolicy.featureOf(StandardMethod.CHATS_SEND));
        assertEquals(BotFeature.CALLS, BotPolicy.featureOf(StandardMethod.P2P_SIGNAL));
        for(StandardMethod method : StandardMethod.values())
        {
            if(method.getFunctionSet() == FunctionSet.CHATS && method.getName().endsWith("Direct"))
            {
                assertEquals(BotFeature.DIRECT_CHATS, BotPolicy.featureOf(method), method.getName());
            }

            if(method.getFunctionSet() == FunctionSet.PROXY)
            {
                assertEquals(BotFeature.REMOTE, BotPolicy.featureOf(method), method.getName());
            }
        }
    }
}
