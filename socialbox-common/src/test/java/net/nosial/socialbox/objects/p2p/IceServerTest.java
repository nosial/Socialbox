package net.nosial.socialbox.objects.p2p;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class IceServerTest
{
    private static final long NOW = 1_700_000_000_000L;

    @Test
    public void keepsStunAndTurnEntries()
    {
        assertTrue(new IceServer(List.of("stun:stun.example:3478"), null, null, 0).isUsable(NOW));
        assertTrue(new IceServer(List.of("turns:turn.example:5349?transport=tcp", "TURN:turn.example:3478"), "u", "c", NOW + 1).isUsable(NOW));
    }

    @Test
    public void dropsOtherSchemesAndEmptyUrls()
    {
        assertFalse(new IceServer(List.of("https://evil.example"), null, null, 0).isUsable(NOW));
        assertFalse(new IceServer(List.of("stun:ok.example", "javascript:x"), null, null, 0).isUsable(NOW));
        assertFalse(new IceServer(List.of("stun:"), null, null, 0).isUsable(NOW));
        assertFalse(new IceServer(List.of(), null, null, 0).isUsable(NOW));
    }

    @Test
    public void dropsOversizedFields()
    {
        String big = "x".repeat(IceServer.MAX_FIELD + 1);
        assertFalse(new IceServer(List.of("stun:" + big), null, null, 0).isUsable(NOW));
        assertFalse(new IceServer(List.of("turn:t.example"), big, "c", NOW + 1).isUsable(NOW));
        assertFalse(new IceServer(List.of("turn:t.example"), "u", big, NOW + 1).isUsable(NOW));
        assertFalse(new IceServer(Collections.nCopies(IceServer.MAX_SERVERS + 1, "stun:s.example"), null, null, 0).isUsable(NOW));
    }

    @Test
    public void dropsExpiredCredentials()
    {
        assertFalse(new IceServer(List.of("turn:t.example"), "u", "c", NOW).isUsable(NOW));
    }

    @Test
    public void keepsAtMostEightAndSkipsNulls()
    {
        List<IceServer> servers = new ArrayList<>();
        servers.add(null);
        for(int i = 0; i < 20; i++)
        {
            servers.add(new IceServer(List.of("stun:s" + i + ".example"), null, null, 0));
        }

        List<IceServer> usable = IceServer.usable(servers, NOW);
        assertEquals(IceServer.MAX_SERVERS, usable.size());
        assertEquals("stun:s0.example", usable.getFirst().urls().getFirst());
        assertEquals(List.of(), IceServer.usable(null, NOW));
    }
}
