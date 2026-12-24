package net.nosial.socialbox.client.integration.sync;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.encoding.LpReader;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.client.classes.KeyRing;
import net.nosial.socialbox.objects.sync.SyncEntry;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.sync.SyncWrite;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.SyncMethods;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailFolder;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import java.util.concurrent.CompletableFuture;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = FunctionSet.INBOX)
public class SyncConflictTest extends SocialboxTestCase
{
    private static final String COLLECTION = "test.conflicts";
    private static final int SESSIONS = 5;
    private static final int WRITES = 8;

    @Test
    public void testFiveSessionsWriteOneCollection() throws Exception
    {
        TestUser user = this.register("conflicts", this.home);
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
        TestUser user = this.register("purged", this.home);
        SocialboxClient other = this.signIn(user.identity());
        user.client().sync().put(COLLECTION, "kept", new byte[]{1});
        user.client().sync().put(COLLECTION, "gone", new byte[]{2});
        user.client().sync().delete(COLLECTION, "gone");

        Field field = SyncMethods.class.getDeclaredField("tombstones");
        field.setAccessible(true);
        @SuppressWarnings("unchecked") Map<String, Long> tombstones = (Map<String, Long>) field.get(user.client().sync());
        String fresh = "test.fresh";
        Field lock = SyncMethods.class.getDeclaredField("lock");
        lock.setAccessible(true);
        synchronized(lock.get(user.client().sync()))
        {
            tombstones.put(HexFormat.of().formatHex(SyncCryptography.headId(user.client().requireKeyRing().indexKey(), fresh)), 7L);
        }

        byte[] reborn = "reborn".getBytes(StandardCharsets.UTF_8);
        user.client().sync().put(fresh, "note", reborn);
        assertArrayEquals(reborn, other.sync().get(fresh, "note"));
        user.client().sync().put(COLLECTION, "gone", reborn);
        other.sync().pull();
        assertArrayEquals(reborn, other.sync().get(COLLECTION, "gone"));
        assertEquals(List.of("gone", "kept"), other.sync().list(COLLECTION));
    }

    @Test
    public void testDuplicateNames()
    {
        TestUser user = this.register("duplicate", this.home);
        SocialboxClient other = this.signIn(user.identity());
        SyncMethods sync = user.client().sync();
        sync.put(COLLECTION, "twice", new byte[]{1});

        KeyRing ring = user.client().requireKeyRing();
        long generation = ring.getGeneration();
        byte[] headId = SyncCryptography.headId(ring.indexKey(), COLLECTION);
        SyncRecord head = sync.get(List.of(headId)).getFirst();
        LpReader old = new LpReader(SyncCryptography.openRecord(ring.syncKey(generation), user.address(), headId, head.revision(), generation, head.value()).value());
        byte[] first = sync.list(0, null).items().stream().filter(item -> !Arrays.equals(headId, item.recordId())).max(Comparator.comparingLong(SyncRecord::modseq)).orElseThrow().recordId();
        long counter = old.integer();
        long count = old.integer();
        byte[] id = Cryptography.randomBytes(SyncCryptography.RECORD_ID_LENGTH);
        byte[] digest = SyncCryptography.digestAdd(old.lp(), SyncCryptography.digestTerm(ring.digestKey(generation), id, 1));
        byte[] record = SyncCryptography.sealRecord(ring.syncKey(generation), user.address(), id, 1, generation, new SyncEntry(COLLECTION, "twice", new byte[]{2}));
        byte[] newHead = SyncCryptography.sealRecord(ring.syncKey(generation), user.address(), headId, head.revision() + 1, generation,
                new SyncEntry(COLLECTION, "", new LpWriter().integer(counter + 1).integer(count + 1).lp(digest).toByteArray()));
        sync.put(List.of(new SyncWrite(id, 0, generation, record), new SyncWrite(headId, head.revision(), generation, newHead)));

        other.sync().pull();
        List<SyncRecord> live = sync.list(0, null).items().stream().filter(item -> !item.isDeleted() && !Arrays.equals(headId, item.recordId()))
                .filter(item -> SyncCryptography.openRecord(ring.syncKey(item.generation()), user.address(), item.recordId(), item.revision(), item.generation(), item.value())
                        .collection().equals(COLLECTION)).toList();
        assertEquals(1, live.size());
        boolean ours = Arrays.equals(id, live.getFirst().recordId());
        assertEquals(Arrays.compareUnsigned(id, first) < 0, ours);
        sync.pull();
        assertArrayEquals(new byte[]{(byte) (ours ? 2 : 1)}, sync.get(COLLECTION, "twice"));
        assertArrayEquals(sync.get(COLLECTION, "twice"), other.sync().get(COLLECTION, "twice"));
    }


    @Test
    public void testConcurrentStateChangesMerge() throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        assertEquals(DeliveryStatus.DELIVERED, alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hi", "Two devices"))
                .results().getFirst().status());
        SocialboxClient laptop = this.track(SocialboxClient.builder().identity(bob.identity()).transport(TransportType.HTTP).connect());
        MailboxEntry onPhone = eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
        MailboxEntry onLaptop = eventually(() -> laptop.inbox().sync(), entries -> !entries.isEmpty()).getFirst();

        for(int round = 0; round < 5; round++)
        {
            String phoneFlag = "phone-" + round;
            String laptopFlag = "laptop-" + round;
            CompletableFuture<Void> phone = CompletableFuture.runAsync(() -> bob.client().inbox().setFlag(onPhone, phoneFlag, true));
            CompletableFuture<Void> other = CompletableFuture.runAsync(() -> laptop.inbox().setFlag(onLaptop, laptopFlag, true));
            phone.join();
            other.join();
            bob.client().sync().invalidate();
            List<String> flags = bob.client().inbox().getState(onPhone).flags();
            assertTrue(flags.contains(phoneFlag) && flags.contains(laptopFlag), "both devices' flags are kept: " + flags);
        }

        assertTrue(!bob.client().inbox().getState(onPhone).flags().contains(MailFolder.FLAG_ANSWERED));
    }

    @Test
    public void testRewriteAfterDelete()
    {
        TestUser alice = this.register("alice", this.home);
        alice.client().sync().put("test.notes", "draft", new byte[]{1});
        alice.client().sync().delete("test.notes", "draft");
        alice.client().sync().put("test.notes", "draft", new byte[]{2});
        SocialboxClient laptop = this.signIn(alice.identity());
        laptop.sync().delete("test.notes", "draft");
        alice.client().sync().invalidate();
        alice.client().sync().put("test.notes", "draft", new byte[]{3});
        assertEquals(3, laptop.sync().getAll("test.notes").get("draft")[0]);
    }
}
