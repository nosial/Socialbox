package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.bots.BotFeature;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BotPolicyTest
{
    private static final Set<StandardMethod> DECIDED_PER_CALL = EnumSet.of(StandardMethod.CHATS_SIGNAL);

    @Test
    public void testEveryGatedMethodNeedsAFeature()
    {
        Set<FunctionSet> gated = EnumSet.of(FunctionSet.FILES, FunctionSet.BOARDS, FunctionSet.CHATS, FunctionSet.PROXY, FunctionSet.P2P);
        for(StandardMethod method : StandardMethod.values())
        {
            BotFeature feature = BotPolicy.featureOf(method);
            if(method == StandardMethod.BOTS_PUT_PICTURE)
            {
                continue;
            }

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
    public void testRefusedToEveryBot()
    {
        for(StandardMethod method : List.of(StandardMethod.BOARDS_LIST_DIRECTORY, StandardMethod.CHATS_LIST_DIRECTORY, StandardMethod.CHATS_REQUEST_JOIN,
                StandardMethod.INBOX_REQUEST, StandardMethod.CHATS_CREATE, StandardMethod.BOARDS_CREATE, StandardMethod.SETTINGS_ERASE_ACCOUNT))
        {
            assertTrue(BotPolicy.isRefused(method), method.getName());
        }

        // What a bot needs to be added, to recover its own chats and to describe itself
        Set<StandardMethod> own = EnumSet.of(StandardMethod.BOTS_SET_COMMANDS, StandardMethod.BOTS_SET_REQUIREMENTS, StandardMethod.BOTS_PUT_PICTURE);
        for(StandardMethod method : List.of(StandardMethod.CHATS_JOIN, StandardMethod.CHATS_APPEND, StandardMethod.CHATS_LIST_DIRECT, StandardMethod.BOARDS_APPEND))
        {
            assertFalse(BotPolicy.isRefused(method), method.getName());
        }

        for(StandardMethod method : StandardMethod.values())
        {
            if(method.getFunctionSet() == FunctionSet.BOTS)
            {
                assertEquals(!own.contains(method), BotPolicy.isRefused(method), method.getName());
            }
        }
    }

    @Test
    public void testFeaturesPerSet()
    {
        assertNull(BotPolicy.featureOf(StandardMethod.INBOX_LIST), "Every bot reads its mailbox, which carries its invitations and grants");
        assertEquals(BotFeature.FILES, BotPolicy.featureOf(StandardMethod.FILES_CREATE));
        assertEquals(BotFeature.BOARDS, BotPolicy.featureOf(StandardMethod.BOARDS_APPEND));
        assertEquals(BotFeature.GROUPS, BotPolicy.featureOf(StandardMethod.CHATS_SEND));
        assertEquals(BotFeature.CALLS, BotPolicy.featureOf(StandardMethod.P2P_SIGNAL));
        assertEquals(BotFeature.ALIASES, BotPolicy.featureOf(StandardMethod.BOTS_PUT_PICTURE));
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
