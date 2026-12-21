package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import org.junit.jupiter.api.Test;

import java.util.HexFormat;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ServerBlocksTest
{
    @Test
    public void testMatches()
    {
        byte[] accountId = Cryptography.randomBytes(32);
        Set<String> entries = Set.of("alice@example.org", "host@bad.org", HexFormat.of().formatHex(accountId));
        assertTrue(ServerBlocks.matches(entries, new PeerAddress("alice", "example.org"), null));
        assertFalse(ServerBlocks.matches(entries, new PeerAddress("bob", "example.org"), null));
        assertFalse(ServerBlocks.matches(entries, PeerAddress.host("example.org"), null), "an account block reached its server");

        assertTrue(ServerBlocks.matches(entries, new PeerAddress("anyone", "BAD.org"), null));
        assertTrue(ServerBlocks.matches(entries, PeerAddress.host("bad.org"), null));
        assertFalse(ServerBlocks.matches(entries, new PeerAddress("anyone", "sub.bad.org"), null));

        assertTrue(ServerBlocks.matches(entries, new PeerAddress("moved", "other.org"), accountId));
        assertFalse(ServerBlocks.matches(entries, new PeerAddress("moved", "other.org"), Cryptography.randomBytes(32)));
    }
}
