package net.nosial.socialbox.client.integration.history;

import net.nosial.socialbox.client.classes.LocalHistory;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.files.archive.ArchiveSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class HistoryNamesTest extends SocialboxTestCase
{
    @Test
    public void testFileNames()
    {
        String board = LocalHistory.fileName("!tech@coffee.com");
        String chat = LocalHistory.fileName("#tech@coffee.com");
        assertFalse(board.equals(chat));
        assertEquals("_21tech@coffee.com", board);
        assertEquals("_23tech@coffee.com", chat);
        assertEquals("inbox", LocalHistory.fileName("inbox"));
        assertFalse(LocalHistory.fileName("!my_board@coffee.com").equals(LocalHistory.fileName("!my-board@coffee.com")));
        for(String name : List.of("!tech@coffee.com", "#tech@coffee.com", "inbox", "!my_board@coffee.com", "#" + "ab".repeat(32) + "@teapot.com", "naïve"))
        {
            assertEquals(name, LocalHistory.nameOf(LocalHistory.fileName(name)));
        }

        assertNull(LocalHistory.nameOf("_tech@coffee.com"));
    }

    @Test
    public void testSeparateArchives(@TempDir Path directory) throws Exception
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        try(LocalHistory history = alice.client().openHistory(directory))
        {
            history.keep("!tech@coffee.com", "item", 1000, "board post");
            history.keep("#tech@coffee.com", "item", 2000, "chat message");
            history.flush();
            assertEquals("board post", history.get("!tech@coffee.com", "item", String.class));
            assertEquals("chat message", history.get("#tech@coffee.com", "item", String.class));
            assertEquals(List.of("!tech@coffee.com", "#tech@coffee.com").stream().sorted().toList(), history.list().stream().sorted().toList());
        }

        assertTrue(Files.exists(directory.resolve("_21tech@coffee.com" + ArchiveSet.EXTENSION)));
        assertTrue(Files.exists(directory.resolve("_23tech@coffee.com" + ArchiveSet.EXTENSION)));
    }
}
