package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.sync.SyncWrite;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SyncStoreTest extends SocialboxTestCase
{
    private static final String NOTES = "test.notes";

    @Test
    public void testStoresAreSeparate()
    {
        TestUser alice = this.register("alice", this.remote);
        TestUser bob = this.register("bob", this.remote);
        alice.client().sync().put(NOTES, "diary", "dear diary".getBytes(StandardCharsets.UTF_8));
        assertNull(bob.client().sync().get(NOTES, "diary"));
        assertTrue(bob.client().sync().list(0, null).items().isEmpty());
    }

    @Test
    public void testConflicts()
    {
        TestUser user = this.register("conflict", this.remote);
        SocialboxClient laptop = this.signIn(user.identity());
        user.client().sync().put(NOTES, "a", new byte[]{1});
        laptop.sync().put(NOTES, "b", new byte[]{2});
        user.client().sync().put(NOTES, "c", new byte[]{3});
        assertEquals(List.of("a", "b", "c"), laptop.sync().list(NOTES));

        byte[] head = SyncCryptography.recordId(user.client().requireKeyRing().indexKey(), NOTES, "");
        SyncRecord current = user.client().sync().get(List.of(head)).getFirst();
        assertError(StandardError.SYNC_CONFLICT, () -> user.client().sync().put(List.of(new SyncWrite(head, current.revision() - 1,
                current.generation(), current.value()))));
    }

    @Test
    public void testMalformedWrites()
    {
        TestUser user = this.register("malformed", this.home);
        byte[] id = new byte[32];
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().sync().put(List.of(new SyncWrite(new byte[5], 0, 1,
                new byte[256 + Cryptography.SEAL_OVERHEAD]))));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().sync().put(List.of(new SyncWrite(id, 0, 1, new byte[300]))));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().sync().put(List.of(new SyncWrite(id, 0, 9,
                new byte[256 + Cryptography.SEAL_OVERHEAD]))));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().sync().put(List.of(new SyncWrite(id, 0, 1, null))));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().sync().put(List.of(
                new SyncWrite(id, 0, 1, new byte[256 + Cryptography.SEAL_OVERHEAD]), new SyncWrite(id, 0, 1, new byte[256 + Cryptography.SEAL_OVERHEAD]))));
        assertTrue(user.client().sync().list(0, null).items().isEmpty());
    }

    @Test
    public void testParallelWritersOneWins()
    {
        int writers = 8;
        TestUser user = this.register("race", this.home);
        List<SocialboxClient> sessions = parallel(writers, index -> index == 0 ? user.client() : this.signIn(user.identity()));
        byte[] id = Cryptography.randomBytes(32);
        for(long revision = 0; revision < 3; revision++)
        {
            long expected = revision;
            List<byte[]> written = parallel(writers, index ->
            {
                byte[] value = new byte[256 + Cryptography.SEAL_OVERHEAD];
                value[0] = (byte) (index + 1);
                try
                {
                    sessions.get(index).sync().put(List.of(new SyncWrite(id, expected, 1, value)));
                    return value;
                }
                catch(SocialboxException e)
                {
                    assertEquals(StandardError.SYNC_CONFLICT, e.getError(), e.getMessage());
                    return null;
                }
            });

            List<byte[]> winners = written.stream().filter(value -> value != null).toList();
            assertEquals(1, winners.size(), "revision " + expected);
            SyncRecord stored = user.client().sync().get(List.of(id)).getFirst();
            assertEquals(expected + 1, stored.revision());
            assertArrayEquals(winners.getFirst(), stored.value());
        }
    }
}
