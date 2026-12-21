package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.server.classes.ContainerRefs.Candidate;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ContainerRefsTest
{
    private static final String ALICE = "alice@coffee.com";
    private static final String BOB = "bob@teapot.com";
    private static final String CAROL = "carol@milk.com";

    private static List<Candidate> files(int count, long size)
    {
        return IntStream.range(0, count).mapToObj(i -> new Candidate(UUID.randomUUID(), size)).toList();
    }

    private static List<UUID> ids(List<Candidate> files)
    {
        return files.stream().map(Candidate::file).toList();
    }

    private static List<UUID> choose(Map<String, Long> held, String uploader, long needed, Map<String, List<Candidate>> files)
    {
        return ContainerRefs.choose(held, uploader, needed, owner -> files.getOrDefault(owner, List.of()));
    }

    @Test
    public void testOwnFilesGoFirstAndNoMoreThanNeeded()
    {
        List<Candidate> alice = files(5, 10);
        List<Candidate> bob = files(50, 10);
        assertEquals(ids(alice.subList(0, 2)), choose(Map.of(ALICE, 60L, BOB, 500L), ALICE, 15, Map.of(ALICE, alice, BOB, bob)));
    }

    @Test
    public void testLargestHolderGoesNext()
    {
        List<Candidate> bob = files(50, 10);
        List<Candidate> carol = files(20, 10);
        assertEquals(ids(bob.subList(0, 3)), choose(Map.of(ALICE, 30L, BOB, 500L, CAROL, 200L), ALICE, 30, Map.of(BOB, bob, CAROL, carol)));
    }

    @Test
    public void testLargeUploadCannotWipeSmallerHolders()
    {
        Map<String, List<Candidate>> files = Map.of(BOB, files(10, 10), CAROL, files(10, 10));
        assertNull(choose(Map.of(ALICE, 900L, BOB, 100L, CAROL, 100L), ALICE, 100, files));
        assertNull(choose(Map.of(ALICE, 80L, BOB, 100L), ALICE, 30, files));
        assertEquals(2, choose(Map.of(ALICE, 80L, BOB, 100L), ALICE, 20, files).size());
    }

    @Test
    public void testManyAccountsOfOneDomainCountAsOne()
    {
        Map<String, Long> held = new HashMap<>(Map.of(BOB, 300L));
        IntStream.range(0, 10).forEach(i -> held.put("sock" + i + "@coffee.com", 100L));
        held.put(ALICE, 50L);
        assertNull(choose(held, ALICE, 50, Map.of(BOB, files(30, 10))));

        held.put(CAROL, 50L);
        List<Candidate> sock = files(10, 10);
        List<UUID> chosen = choose(held, CAROL, 50, Map.of("sock3@coffee.com", sock, BOB, files(30, 10)));
        assertEquals(5, chosen.size());
        assertTrue(ids(sock).containsAll(chosen));
    }

    @Test
    public void testNothingToDrop()
    {
        assertNull(choose(Map.of(ALICE, 10L, BOB, 1000L), ALICE, 10, Map.of()));
    }
}
