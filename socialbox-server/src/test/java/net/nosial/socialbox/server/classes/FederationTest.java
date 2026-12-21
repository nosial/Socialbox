package net.nosial.socialbox.server.classes;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class FederationTest
{
    @Test
    public void testCallsTakeAnOpenConnection()
    {
        assertEquals(2, Federation.chooseSlot(2, 4, slot -> true), "open connections take turns");
        assertEquals(0, Federation.chooseSlot(2, 4, slot -> slot == 0), "a closed one leaves its turn to an open one");
        assertEquals(2, Federation.chooseSlot(2, 4, slot -> false), "without an open one the call opens its own");
    }
}
