package net.nosial.socialbox.server.classes.stores;

import net.nosial.socialbox.server.classes.configuration.StoreConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TransientStoreTest
{
    @TempDir
    Path directory;

    public record Item(String name, long count)
    {
    }

    private void open(long budget, StoreConfiguration.Durability durability)
    {
        TransientStore.open(new StoreConfiguration(this.directory, budget, 128, durability, 2, 3_600_000));
    }

    @AfterEach
    public void close()
    {
        TransientStore.shutdown();
    }

    @Test
    public void testSnapshotAndRestart()
    {
        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        StoreMap<Item> map = TransientStore.map("items", Item.class);
        StoreStream<Item> stream = TransientStore.stream("events", Item.class);
        map.put("alice", "a", new Item("a", 1), 0);
        map.put("alice", "gone", new Item("gone", 1), System.currentTimeMillis() - 1);
        for(int i = 1; i <= 10; i++)
        {
            stream.append("alice", new Item("e" + i, i));
        }

        stream.put("alice", "k", new Item("first", 0));
        long moved = stream.put("alice", "k", new Item("second", 0));
        stream.trim("alice", 3);
        TransientStore.shutdown();

        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        assertEquals(new Item("a", 1), map.get("alice", "a"));
        assertNull(map.get("alice", "gone"));
        assertEquals(3, stream.floor("alice"));
        assertEquals(moved, stream.last("alice"));
        List<StoreStream.Entry<Item>> after = stream.after("alice", 0, 100);
        assertEquals(8, after.size());
        assertEquals("e4", after.getFirst().value().name());
        assertEquals("second", stream.get("alice", "k").value().name());
        assertEquals(13, stream.append("alice", new Item("next", 0)));
    }

    @Test
    public void testRemoveKeysOfEveryOwner()
    {
        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        StoreQueue<Item> queue = TransientStore.queue("outbound", Item.class);
        for(String domain : List.of("coffee.com", "teapot.com"))
        {
            queue.put(domain, "alice/1", new Item("a", 1), 0);
            queue.put(domain, "bob/1", new Item("b", 1), 0);
        }

        queue.removeKeys(key -> key.startsWith("alice/"));
        assertEquals(List.of("bob/1"), queue.list("coffee.com").stream().map(StoreQueue.Item::key).toList());
        assertEquals(List.of("bob/1"), queue.list("teapot.com").stream().map(StoreQueue.Item::key).toList());
    }

    @Test
    public void testScanStopsEarly()
    {
        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        StoreStream<Item> stream = TransientStore.stream("events", Item.class);
        for(int i = 1; i <= 10; i++)
        {
            stream.append("alice", new Item("e" + i, i));
        }

        assertEquals(stream.after("alice", 2, 5), stream.scan("alice", 2, 5, null).toList());
        assertEquals(0, stream.scan("nobody", 0, 5, null).count());

        List<Long> read = new ArrayList<>();
        Iterator<StoreStream.Entry<Item>> entries = stream.scan("alice", 0, 100, item -> read.add(item.count())).iterator();
        assertEquals("e1", entries.next().value().name());
        assertEquals(List.of(1L), read);
    }

    @Test
    public void testCrashRecovery() throws IOException
    {
        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        StoreQueue<Item> queue = TransientStore.queue("outbound", Item.class);
        queue.put("teapot.com", "d1", new Item("d1", 0), 0);
        queue.put("teapot.com", "d2", new Item("d2", 0), 0);
        queue.remove("teapot.com", "d1");
        TransientStore.barrier();
        TransientStore.crash();

        try(FileChannel journal = FileChannel.open(this.latestJournal(), StandardOpenOption.WRITE, StandardOpenOption.APPEND))
        {
            journal.write(ByteBuffer.wrap(new byte[]{0, 0, 0, 40, 1, 2, 3}));
        }

        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        assertNull(queue.get("teapot.com", "d1"));
        assertEquals("d2", queue.get("teapot.com", "d2").value().name());
        queue.put("teapot.com", "d3", new Item("d3", 0), 0);
        TransientStore.barrier();
        TransientStore.crash();
        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        assertEquals(2, queue.count("teapot.com"));
    }

    @Test
    public void testSpillAndCompact() throws IOException
    {
        this.open(1024, StoreConfiguration.Durability.NONE);
        StoreStream<byte[]> blobs = TransientStore.stream("blobs", byte[].class);
        byte[][] values = new byte[50][];
        for(int i = 0; i < values.length; i++)
        {
            values[i] = new byte[1000 + i];
            Arrays.fill(values[i], (byte) i);
            blobs.append("chat", values[i]);
        }

        assertTrue(TransientStore.get().getMemoryBytes() <= 1024);
        try(var files = Files.list(this.directory))
        {
            assertTrue(files.anyMatch(file -> file.getFileName().toString().startsWith("segment-")));
        }

        blobs.trim("chat", 45);
        TransientStore.get().snapshot();
        TransientStore.shutdown();
        this.open(1024, StoreConfiguration.Durability.NONE);
        List<StoreStream.Entry<byte[]>> left = blobs.after("chat", 0, 100);
        assertEquals(5, left.size());
        for(StoreStream.Entry<byte[]> entry : left)
        {
            assertArrayEquals(values[(int) entry.seq() - 1], entry.value());
        }
    }

    @Test
    public void testQueueLeases()
    {
        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.ALWAYS);
        StoreQueue<Item> queue = TransientStore.queue("work", Item.class);
        long now = System.currentTimeMillis();
        queue.put("a", "1", new Item("one", 0), now - 10);
        queue.put("a", "2", new Item("two", 0), now + 60_000);
        List<StoreQueue.Item<Item>> claimed = queue.claim(now, 1_000, 10, null);
        assertEquals(1, claimed.size());
        assertTrue(queue.claim(now, 1_000, 10, null).isEmpty());
        assertEquals(1, queue.claim(now + 1_001, 1_000, 10, null).size());
        assertFalse(queue.claim(now + 60_001 + 1_000, 1_000, 10, (owner, key) -> key.equals("1")).isEmpty());
    }

    private Path latestJournal() throws IOException
    {
        List<Journal.Generation> journals = Journal.list(this.directory);
        return journals.getLast().file();
    }

    @Test
    public void testGroupCommitSurvivesCrash() throws Exception
    {
        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        StoreStream<Item> stream = TransientStore.stream("mail", Item.class);
        int writers = 32;
        int each = 200;
        Set<Long> acknowledged = ConcurrentHashMap.newKeySet();
        List<Thread> threads = new ArrayList<>();
        for(int w = 0; w < writers; w++)
        {
            int writer = w;
            threads.add(Thread.ofVirtual().start(() ->
            {
                for(int i = 0; i < each; i++)
                {
                    long seq = stream.append("alice", new Item("w" + writer, i));
                    TransientStore.barrier();
                    acknowledged.add(seq);
                }
            }));
        }

        for(Thread thread : threads)
        {
            thread.join();
        }

        long last = stream.last("alice");
        TransientStore.crash();
        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        Set<Long> recovered = new HashSet<>();
        stream.after("alice", 0, Integer.MAX_VALUE).forEach(entry -> recovered.add(entry.seq()));
        assertEquals(writers * each, acknowledged.size());
        assertTrue(recovered.containsAll(acknowledged));
        assertTrue(stream.append("alice", new Item("after", 0)) > last);
    }

    @Test
    public void testAtomicGroups() throws IOException
    {
        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        StoreMap<Item> results = TransientStore.map("results", Item.class);
        StoreQueue<Item> outbound = TransientStore.queue("outbound", Item.class);
        TransientStore.atomically(() ->
        {
            results.put("alice", "d1", new Item("queued", 0), 0);
            outbound.put("teapot.com", "d1", new Item("d1", 0), 0);
        });
        TransientStore.barrier();
        TransientStore.atomically(() ->
        {
            results.put("alice", "d2", new Item("queued", 0), 0);
            outbound.put("teapot.com", "d2", new Item("d2", 0), 0);
        });
        TransientStore.barrier();
        TransientStore.crash();

        Path journal = this.latestJournal();
        try(FileChannel channel = FileChannel.open(journal, StandardOpenOption.WRITE))
        {
            channel.truncate(channel.size() - 20);
        }

        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        assertNotNull(results.get("alice", "d1"));
        assertNotNull(outbound.get("teapot.com", "d1"));
        assertEquals(results.get("alice", "d2") == null, outbound.get("teapot.com", "d2") == null);
        assertNull(results.get("alice", "d2"));
    }

    @Test
    public void testSnapshotDuringWrites() throws Exception
    {
        this.open(4096, StoreConfiguration.Durability.GROUP);
        StoreStream<byte[]> stream = TransientStore.stream("relay", byte[].class);
        StoreMap<Item> map = TransientStore.map("acks", Item.class);
        AtomicBoolean running = new AtomicBoolean(true);
        CountDownLatch started = new CountDownLatch(1);
        Thread writer = Thread.ofVirtual().start(() ->
        {
            long i = 0;
            while(running.get())
            {
                byte[] value = new byte[(int) (100 + i % 900)];
                Arrays.fill(value, (byte) i);
                stream.append("bob", value);
                stream.put("bob", "pinned", new byte[]{(byte) i});
                map.put("bob", "position", new Item("p", i), 0);
                if(i % 50 == 0)
                {
                    stream.trim("bob", Math.max(0, stream.last("bob") - 100));
                }

                if(i++ == 100)
                {
                    started.countDown();
                }
            }
        });

        started.await();
        for(int i = 0; i < 5; i++)
        {
            TransientStore.get().snapshot();
        }

        running.set(false);
        writer.join();
        TransientStore.barrier();
        long last = stream.last("bob");
        long floor = stream.floor("bob");
        List<StoreStream.Entry<byte[]>> before = stream.after("bob", 0, Integer.MAX_VALUE);
        Item position = map.get("bob", "position");
        TransientStore.crash();

        this.open(4096, StoreConfiguration.Durability.GROUP);
        assertEquals(last, stream.last("bob"));
        assertEquals(floor, stream.floor("bob"));
        assertEquals(position, map.get("bob", "position"));
        List<StoreStream.Entry<byte[]>> after = stream.after("bob", 0, Integer.MAX_VALUE);
        assertEquals(before.size(), after.size());
        for(int i = 0; i < before.size(); i++)
        {
            assertEquals(before.get(i).seq(), after.get(i).seq());
            assertArrayEquals(before.get(i).value(), after.get(i).value());
        }

        assertEquals(1, stream.after("bob", 0, Integer.MAX_VALUE).stream().filter(entry -> "pinned".equals(entry.key())).count());
    }

    @Test
    public void testConcurrentOwners() throws Exception
    {
        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        StoreStream<Item> stream = TransientStore.stream("items", Item.class);
        StoreMap<Item> map = TransientStore.map("deliveries", Item.class);
        StoreQueue<Item> queue = TransientStore.queue("outbound", Item.class);
        int owners = 64;
        int writes = 200;
        List<Thread> writers = new ArrayList<>();
        for(int o = 0; o < owners; o++)
        {
            String owner = "owner" + o;
            writers.add(Thread.ofVirtual().start(() ->
            {
                for(int i = 0; i < writes; i++)
                {
                    long count = i;
                    TransientStore.atomically(() ->
                    {
                        stream.append(owner, new Item(owner, count));
                        map.put(owner, "last", new Item(owner, count), 0);
                    });
                    queue.put(owner, "q" + i, new Item(owner, count), 0);
                }
            }));
        }

        Thread snapshots = Thread.ofVirtual().start(() ->
        {
            for(int i = 0; i < 5; i++)
            {
                TransientStore.get().snapshot();
                queue.claim(System.currentTimeMillis(), 60_000, 10, null);
            }
        });

        for(Thread writer : writers)
        {
            writer.join();
        }

        snapshots.join();
        TransientStore.barrier();
        TransientStore.crash();

        this.open(64L * 1024 * 1024, StoreConfiguration.Durability.GROUP);
        for(int o = 0; o < owners; o++)
        {
            String owner = "owner" + o;
            assertEquals(writes, stream.after(owner, 0, Integer.MAX_VALUE).size());
            assertEquals(writes, stream.last(owner));
            assertEquals(new Item(owner, writes - 1), map.get(owner, "last"));
            assertEquals(writes, queue.count(owner));
        }
    }
}
