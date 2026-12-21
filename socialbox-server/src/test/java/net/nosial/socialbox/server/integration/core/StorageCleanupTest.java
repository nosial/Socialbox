package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.enums.CleanupScope;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.CleanupResult;
import net.nosial.socialbox.objects.UsageEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers({FunctionSet.INBOX, FunctionSet.CHATS})
public class StorageCleanupTest extends SocialboxTestCase
{
    private static final String COLLECTION = "core.cleanup-test";

    @Test
    public void testCleanupKeepsOtherDevicesWorking(@TempDir Path directory) throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        SocialboxClient phone = alice.client();
        SocialboxClient laptop = this.signIn(alice.identity());
        for(int i = 0; i < 3; i++)
        {
            bob.client().inbox().send(MailDraft.mail(List.of(alice.address()), "Mail " + i, "Body " + i));
        }

        eventually(() ->
        {
            phone.inbox().sync();
            return phone.inbox().listEntries();
        }, entries -> entries.size() == 3);
        phone.inbox().ack(phone.inbox().getCursor());

        CleanupResult first = phone.requestCleanup(CleanupScope.INBOX);
        assertEquals(List.of(new CleanupResult.Freed("inbox", 0, 0)), first.freed());
        assertNotNull(find(first.usage(), "inbox"));

        List<MailboxEntry> onLaptop = eventually(() ->
        {
            laptop.inbox().sync();
            return laptop.inbox().listEntries();
        }, entries -> entries.size() == 3);
        laptop.inbox().ack(laptop.inbox().getCursor());
        long before = find(phone.getUsage(), "inbox").bytes();
        CleanupResult second = phone.requestCleanup(CleanupScope.INBOX);
        assertEquals(3, second.freed().getFirst().items());
        assertTrue(second.freed().getFirst().bytes() > 0);
        assertTrue(find(second.usage(), "inbox").bytes() < before);
        assertEquals(3, onLaptop.size());

        bob.client().inbox().send(MailDraft.mail(List.of(alice.address()), "After", "Still delivered"));
        eventually(() ->
        {
            laptop.inbox().sync();
            return laptop.inbox().listEntries();
        }, entries -> entries.stream().anyMatch(entry -> entry.summary() != null && "After".equals(entry.summary().subject())));
        eventually(() ->
        {
            phone.inbox().sync();
            return phone.inbox().listEntries();
        }, entries -> entries.stream().anyMatch(entry -> entry.summary() != null && "After".equals(entry.summary().subject())));

        for(int i = 0; i < 20; i++)
        {
            phone.sync().put(COLLECTION, "gone" + i, bytes("x"));
            phone.sync().delete(COLLECTION, "gone" + i);
        }

        phone.sync().put(COLLECTION, "kept", bytes("kept"));
        assertEquals(0, phone.requestCleanup(CleanupScope.SYNC).freed().getFirst().items());

        for(int i = 0; i < 2; i++)
        {
            laptop.sync().pull();
            phone.sync().pull();
        }

        assertTrue(phone.requestCleanup(CleanupScope.SYNC).freed().getFirst().items() >= 20);

        laptop.sync().put(COLLECTION, "gone3", bytes("again"));
        phone.sync().pull();
        phone.sync().put(COLLECTION, "phone", bytes("phone"));
        laptop.sync().pull();
        assertEquals(List.of("gone3", "kept", "phone"), laptop.sync().list(COLLECTION).stream().sorted().toList());
        assertEquals(laptop.sync().list(COLLECTION).stream().sorted().toList(), phone.sync().list(COLLECTION).stream().sorted().toList());
        assertEquals("again", new String(phone.sync().get(COLLECTION, "gone3"), StandardCharsets.UTF_8));

        Path source = directory.resolve("data.bin");
        Files.write(source, new byte[10_000]);
        phone.files().upload(source, "data.bin", "application/octet-stream", null);
        CleanupResult all = phone.requestCleanup();
        assertEquals(List.of("inbox", "direct", "sync", "files"), all.freed().stream().map(CleanupResult.Freed::scope).toList());
        assertEquals(0, all.freed().get(3).items());
        assertEquals(1, find(all.usage(), "files").items());
    }

    @Test
    public void testSyncNeverWedges()
    {
        // Pinned to teapot, whose configuration caps the sync store at 1,000 records
        TestUser alice = this.register("alice", TestServers.TEAPOT);
        SocialboxClient phone = alice.client();
        SocialboxClient laptop = this.signIn(alice.identity());
        laptop.sync().pull();

        SocialboxException full = null;
        int written = 0;
        for(int i = 0; i < 1100 && full == null; i++)
        {
            try
            {
                int index = i;
                paced(() -> phone.sync().put(COLLECTION, "r" + index, bytes("value " + index)));
                written++;
            }
            catch(SocialboxException e)
            {
                full = e;
            }
        }

        assertNotNull(full, "the store has a limit");
        assertEquals(StandardError.QUOTA_EXCEEDED, full.getError());
        assertEquals(1000L, ((Number) full.getData("records_limit")).longValue());
        assertEquals(List.of(), full.getData("scopes"));
        assertTrue(written >= 990, "written " + written);

        laptop.sync().pull();
        assertEquals(written, laptop.sync().list(COLLECTION).size());

        for(int i = 0; i < 10; i++)
        {
            int index = i;
            paced(() -> phone.sync().delete(COLLECTION, "r" + index));
        }

        paced(() -> phone.sync().put(COLLECTION, "after", bytes("fits again")));

        for(int i = 10; i < written; i++)
        {
            int index = i;
            paced(() -> phone.sync().delete(COLLECTION, "r" + index));
        }

        for(int i = 0; i < 40; i++)
        {
            int index = i;
            paced(() -> phone.sync().put(COLLECTION, "churn", bytes("c" + index)));
            paced(() -> phone.sync().put(COLLECTION, "t" + index, bytes("t")));
            paced(() -> phone.sync().delete(COLLECTION, "t" + index));
        }

        UsageEntry sync = find(phone.getUsage(), "sync");
        assertTrue(sync.items() <= sync.itemsLimit());

        laptop.sync().pull();
        phone.sync().pull();
        assertEquals(phone.sync().list(COLLECTION).stream().sorted().toList(), laptop.sync().list(COLLECTION).stream().sorted().toList());
        assertEquals("c39", new String(laptop.sync().get(COLLECTION, "churn"), StandardCharsets.UTF_8));
        paced(() -> laptop.sync().put(COLLECTION, "t5", bytes("back")));
        phone.sync().pull();
        assertEquals("back", new String(phone.sync().get(COLLECTION, "t5"), StandardCharsets.UTF_8));
    }

    @Test
    public void testOnlyOwnAccount()
    {
        TestUser bob = this.register("bob", this.remote);
        assertThrows(SocialboxException.class, () -> bob.client().forDomain(this.home).requestCleanup());
        CleanupResult result = bob.client().requestCleanup(CleanupScope.FILES, CleanupScope.DIRECT);
        assertEquals(List.of("files", "direct"), result.freed().stream().map(CleanupResult.Freed::scope).toList());
        assertTrue(result.usage().stream().anyMatch(entry -> entry.scope().equals("sync")));
    }

    private static void paced(Runnable write)
    {
        while(true)
        {
            try
            {
                write.run();
                return;
            }
            catch(SocialboxException e)
            {
                if(!e.is(StandardError.RATE_LIMITED))
                {
                    throw e;
                }

                Object retry = e.getData("retry_after");
                try
                {
                    Thread.sleep(1000L * Math.max(1, retry instanceof Number number ? number.longValue() : 1));
                }
                catch(InterruptedException interrupted)
                {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    private static byte[] bytes(String value)
    {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static UsageEntry find(List<UsageEntry> entries, String scope)
    {
        return entries.stream().filter(entry -> entry.scope().equals(scope)).findFirst().orElseThrow(() -> new AssertionError("No " + scope));
    }
}
