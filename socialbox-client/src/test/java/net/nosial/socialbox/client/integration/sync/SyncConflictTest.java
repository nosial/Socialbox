package net.nosial.socialbox.client.integration.sync;

import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.SyncMethods;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class SyncConflictTest extends SocialboxTestCase
{
    private static final String COLLECTION = "test.conflicts";
    private static final int SESSIONS = 5;
    private static final int WRITES = 8;

    @Test
    public void testFiveSessionsWriteOneCollection() throws Exception
    {
        TestUser user = this.register("conflicts", TestServers.COFFEE);
        List<SocialboxClient> sessions = new ArrayList<>(List.of(user.client()));
        for(int i = 1; i < SESSIONS; i++)
        {
            sessions.add(this.signIn(user.identity()));
        }

        ExecutorService pool = Executors.newFixedThreadPool(SESSIONS);
        try
        {
            List<Future<?>> tasks = new ArrayList<>();
            for(int i = 0; i < SESSIONS; i++)
            {
                SocialboxClient session = sessions.get(i);
                int index = i;
                tasks.add(pool.submit(() ->
                {
                    for(int k = 0; k < WRITES; k++)
                    {
                        session.sync().put(COLLECTION, "s" + index + "-" + k, ("value " + k).getBytes(StandardCharsets.UTF_8));
                        session.sync().update(COLLECTION, "counter", current -> ByteBuffer.allocate(8).putLong((current == null ? 0 :
                                ByteBuffer.wrap(current).getLong()) + 1).array());
                    }

                    // A record deleted and written again at once
                    session.sync().delete(COLLECTION, "s" + index + "-0");
                    session.sync().put(COLLECTION, "s" + index + "-0", "again".getBytes(StandardCharsets.UTF_8));
                    return null;
                }));
            }

            for(Future<?> task : tasks)
            {
                task.get(3, TimeUnit.MINUTES);
            }
        }
        finally
        {
            pool.shutdownNow();
        }

        for(SocialboxClient session : sessions)
        {
            // pull verifies every collection against its head
            session.sync().pull();
            Map<String, byte[]> records = session.sync().getAll(COLLECTION);
            assertEquals(SESSIONS * WRITES + 1, records.size());
            assertEquals(SESSIONS * WRITES, ByteBuffer.wrap(records.get("counter")).getLong());
            assertArrayEquals("again".getBytes(StandardCharsets.UTF_8), records.get("s0-0"));
        }
    }

    @Test
    public void testPurgedTombstoneIsRecreated() throws Exception
    {
        TestUser user = this.register("purged", TestServers.COFFEE);
        SocialboxClient other = this.signIn(user.identity());
        user.client().sync().put(COLLECTION, "kept", new byte[]{1});
        user.client().sync().put(COLLECTION, "gone", new byte[]{2});
        user.client().sync().delete(COLLECTION, "gone");

        // Once the server purged the tombstone, the session holds a revision the server no longer knows
        byte[] recordId = SyncCryptography.recordId(user.client().requireKeyRing().indexKey(), COLLECTION, "gone");
        Field field = SyncMethods.class.getDeclaredField("tombstones");
        field.setAccessible(true);
        @SuppressWarnings("unchecked") Map<String, Long> tombstones = (Map<String, Long>) field.get(user.client().sync());
        String key = HexFormat.of().formatHex(recordId);
        byte[] reborn = "reborn".getBytes(StandardCharsets.UTF_8);
        String fresh = "fresh";
        byte[] freshId = SyncCryptography.recordId(user.client().requireKeyRing().indexKey(), COLLECTION, fresh);
        Field lock = SyncMethods.class.getDeclaredField("lock");
        lock.setAccessible(true);
        synchronized(lock.get(user.client().sync()))
        {
            tombstones.put(key, 7L);
            tombstones.put(HexFormat.of().formatHex(freshId), 4L);
        }

        user.client().sync().put(COLLECTION, fresh, reborn);
        assertArrayEquals(reborn, other.sync().get(COLLECTION, fresh));
        user.client().sync().put(COLLECTION, "gone", reborn);
        other.sync().pull();
        assertArrayEquals(reborn, other.sync().get(COLLECTION, "gone"));
        assertEquals(List.of("fresh", "gone", "kept"), other.sync().list(COLLECTION));
    }
}
