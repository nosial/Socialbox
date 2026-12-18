package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.sync.SyncChange;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.sync.SyncWrite;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SyncMethodsTest extends SocialboxTestCase
{
    @Test
    public void testBatchBounds()
    {
        TestUser user = this.register("batch", this.home);
        List<SyncWrite> overLimit = IntStream.range(0, 101).mapToObj(i -> write(0)).toList();
        List<SyncWrite> overBound = IntStream.range(0, 257).mapToObj(i -> write(0)).toList();
        assertError(StandardError.LIMIT_EXCEEDED, () -> user.client().sync().put(List.of()));
        assertError(StandardError.LIMIT_EXCEEDED, () -> user.client().sync().put(overLimit));
        assertError(StandardError.LIMIT_EXCEEDED, () -> user.client().sync().get(overLimit.stream().map(SyncWrite::recordId).toList()));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().sync().put(overBound));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().sync().get(overBound.stream().map(SyncWrite::recordId).toList()));
        assertTrue(user.client().sync().list(0, null).items().isEmpty());
        assertTrue(user.client().sync().get(List.of(Cryptography.randomBytes(32))).isEmpty());
    }

    @Test
    public void testChangesMoveForward()
    {
        TestUser user = this.register("changes", this.remote);
        List<SyncWrite> writes = IntStream.range(0, 5).mapToObj(i -> write(0)).toList();
        List<SyncChange> changes = user.client().sync().put(writes);
        assertEquals(5, changes.size());

        CursorPage<SyncRecord> page = user.client().sync().list(0, null);
        assertEquals(5, page.items().size());
        for(int i = 1; i < page.items().size(); i++)
        {
            assertTrue(page.items().get(i).modseq() > page.items().get(i - 1).modseq(), "positions went backwards");
        }

        long last = page.items().getLast().modseq();
        byte[] gone = writes.getFirst().recordId();
        user.client().sync().put(List.of(new SyncWrite(gone, 1, 0, null)));
        List<SyncRecord> after = user.client().sync().list(last, null).items();
        assertEquals(1, after.size());
        assertArrayEquals(gone, after.getFirst().recordId());
        assertNull(after.getFirst().value());
        assertTrue(after.getFirst().modseq() > last);

        assertError(StandardError.SYNC_CONFLICT, () -> user.client().sync().put(List.of(new SyncWrite(gone, 0, 1, value()))));
        assertEquals(3, user.client().sync().put(List.of(new SyncWrite(gone, 2, 1, value()))).getFirst().revision());
        assertTrue(user.client().sync().list(after.getFirst().modseq(), null).items().stream().anyMatch(record ->
                Arrays.equals(record.recordId(), gone) && record.value() != null));
    }

    @Test
    public void testBatchesAreWhole()
    {
        TestUser user = this.register("whole", this.third);
        SyncWrite existing = write(0);
        user.client().sync().put(List.of(existing));

        SyncWrite fresh = write(0);
        assertError(StandardError.SYNC_CONFLICT, () -> user.client().sync().put(List.of(fresh, new SyncWrite(existing.recordId(), 0, 1, value()))));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().sync().put(List.of(fresh, fresh)));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().sync().put(List.of(fresh,
                new SyncWrite(Cryptography.randomBytes(32), 0, 0, null))));
        assertTrue(user.client().sync().get(List.of(fresh.recordId())).isEmpty());
        assertEquals(1, user.client().sync().list(0, null).items().size());
    }

    @Test
    public void testStoreBelongsToTheAccount()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        SyncWrite secret = write(0);
        alice.client().sync().put(List.of(secret));
        assertTrue(bob.client().sync().get(List.of(secret.recordId())).isEmpty());
        assertError(StandardError.SYNC_CONFLICT, () -> bob.client().sync().put(List.of(new SyncWrite(secret.recordId(), 1, 1, value()))));

        TestUser visitor = this.register("visitor", this.remote);
        SocialboxClient remote = visitor.client().forDomain(this.home);
        SocialboxClient anonymous = this.anonymous(this.home, TransportType.TCP);
        for(SocialboxClient caller : List.of(remote, anonymous))
        {
            assertNoAccountRefusal(() -> caller.sync().list(0, null));
            assertNoAccountRefusal(() -> caller.sync().get(List.of(secret.recordId())));
            assertNoAccountRefusal(() -> caller.sync().put(List.of(write(0))));
            assertNoAccountRefusal(() -> caller.getKeyBox(true));
        }

        assertEquals(1, alice.client().sync().list(0, null).items().size());
    }

    @Test
    public void testKeyBoxesAndCursors()
    {
        TestUser user = this.register("boxes", this.fourth);
        SocialboxClient laptop = this.signIn(user.identity());
        assertEquals(user.client().getKeyBox(true) == null, laptop.getKeyBox(true) == null);

        List<SyncWrite> writes = new ArrayList<>();
        for(int i = 0; i < 3; i++)
        {
            writes.add(write(0));
        }

        laptop.sync().put(writes);
        assertTrue(user.client().sync().list(Long.MAX_VALUE, null).items().isEmpty());
        assertEquals(1, user.client().sync().list(0, 1).items().size());
        assertCleanAnswer("a cursor before the start", () -> user.client().sync().list(-1, null));
        assertEquals(3, user.client().sync().get(writes.stream().map(SyncWrite::recordId).toList()).size());
    }

    private static SyncWrite write(long revision)
    {
        return new SyncWrite(Cryptography.randomBytes(32), revision, 1, value());
    }

    private static byte[] value()
    {
        return new byte[256 + Cryptography.SEAL_OVERHEAD];
    }
}
