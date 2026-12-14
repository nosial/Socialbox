package net.nosial.socialbox.classes.encoding.capnp;

import net.nosial.socialbox.classes.rpc.RpcMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.updates.UpdateBatch;
import net.nosial.socialbox.objects.updates.UpdatePage;
import org.capnproto.AnyPointer;
import org.capnproto.MessageBuilder;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CapnpSizeTest
{
    /**
     * The estimate is never below what writing the result really takes, and for content-heavy pages stays close to it,
     * so envelopes are packed safely without being packed needlessly small.
     */
    @Test
    public void testEstimatesRealResults()
    {
        List<SyncRecord> records = new ArrayList<>();
        for(int i = 0; i < 20; i++)
        {
            records.add(new SyncRecord(new byte[32], i, 1, new byte[10_000 + i], i + 1));
        }

        CursorPage<SyncRecord> page = new CursorPage<>(records, 20, true, false);
        long written = written(StandardMethod.SYNC_LIST, page);
        long estimate = CapnpSize.estimate(page);
        assertTrue(estimate >= written, estimate + " < " + written);
        assertTrue(estimate <= 2 * written, estimate + " > 2 × " + written);

        List<Object> envelopes = new ArrayList<>();
        for(int i = 0; i < 10; i++)
        {
            envelopes.add(new ChatEnvelope(UUID.randomUUID(), UUID.randomUUID(), 1, new byte[5_000], i + 1));
        }

        UpdateBatch batch = new UpdateBatch(List.of(new UpdatePage("direct", 0, envelopes, 10, false, false, 0L, null)));
        assertTrue(CapnpSize.estimate(batch) >= written(StandardMethod.UPDATES_POLL, batch));

        assertTrue(CapnpSize.estimate(true) >= written(StandardMethod.PING, true));
        String secret = "ÄÖÜ ✓ otpauth://totp/x?secret=ABC";
        assertTrue(CapnpSize.estimate(secret) >= written(StandardMethod.SETTINGS_SET_OTP, secret));
    }

    /**
     * A value of a type the estimate cannot judge is reported as unknown, never guessed.
     */
    @Test
    public void testUnknownType()
    {
        assertEquals(CapnpSize.UNKNOWN, CapnpSize.estimate(new Object()));
        assertEquals(CapnpSize.UNKNOWN, CapnpSize.estimate(List.of(new Object())));
    }

    private static long written(StandardMethod method, Object result)
    {
        MessageBuilder message = new MessageBuilder();
        RpcMethods.writeResults(method, result, message.getRoot(AnyPointer.factory));
        long size = 0;
        for(ByteBuffer segment : message.getSegmentsForOutput())
        {
            size += segment.remaining();
        }

        return size;
    }
}
