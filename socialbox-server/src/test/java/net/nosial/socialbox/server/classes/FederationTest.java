package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.exceptions.SocialboxException;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FederationTest
{
    @Test
    public void testCallsTakeAnOpenConnection()
    {
        assertEquals(2, Federation.chooseSlot(2, 4, slot -> true), "open connections take turns");
        assertEquals(0, Federation.chooseSlot(2, 4, slot -> slot == 0), "a closed one leaves its turn to an open one");
        assertEquals(2, Federation.chooseSlot(2, 4, slot -> false), "without an open one the call opens its own");
    }

    @Test
    public void testAProbeWithoutAnOutcomeLetsTheNextOneTry() throws InterruptedException
    {
        Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
        Federation.Host peer = new Federation.Host("example.com");
        assertFalse(peer.admit(), "a call to a healthy peer is no probe");
        for(int i = 0; i < 5; i++)
        {
            peer.failed("unreachable");
        }

        assertThrows(SocialboxException.class, peer::admit, "the breaker is open");
        Thread.sleep(1_100);
        assertTrue(peer.admit(), "one call probes once the pause is over");
        assertThrows(SocialboxException.class, peer::admit, "only one probe at a time");
        peer.endProbe();
        assertTrue(peer.admit(), "the next call probes after one that never reached the peer");
    }
}
