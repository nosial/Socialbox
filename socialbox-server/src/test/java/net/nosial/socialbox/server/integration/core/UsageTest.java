package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.UsageEntry;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class UsageTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testUsageByScope() throws Exception
    {
        TestUser alice = this.register("alice", TestServers.COFFEE, TransportType.HTTP);
        TestUser bob = this.register("bob", TestServers.TEAPOT, TransportType.HTTP);
        List<UsageEntry> before = alice.client().getUsage();
        assertTrue(before.stream().anyMatch(entry -> entry.scope().equals("sync") && entry.bytesLimit() > 0));
        assertEquals(0, find(before, "files").bytes());

        Path source = this.directory.resolve("data.bin");
        Files.write(source, new byte[100_000]);
        alice.client().files().upload(source, "data.bin", "application/octet-stream", null);
        BoardAddress board = alice.client().boards().create(uniqueName("usage"), BoardSettings.community("Usage", null)).board();
        alice.client().boards().addFile(board, source, "Mine", null);
        bob.client().boards().addFile(board, source, "Theirs", null);

        List<UsageEntry> after = alice.client().getUsage();
        UsageEntry files = find(after, "files");
        assertEquals(2, files.items());
        assertTrue(files.bytes() > 200_000 - 1);
        assertEquals(1, find(after, "files/" + board).items());
        UsageEntry onBoard = find(after, board.toString());
        assertTrue(onBoard.bytes() >= 100_000, "Bob's upload is charged to the board");
        assertEquals(1, alice.client().files().list(board.toString(), 1, null).items().size());

        assertTrue(bob.client().forDomain(TestServers.COFFEE).getUsage().isEmpty());
    }

    private static UsageEntry find(List<UsageEntry> entries, String scope)
    {
        return entries.stream().filter(entry -> entry.scope().equals(scope)).findFirst().orElseThrow(() -> new AssertionError("No " + scope));
    }
}
