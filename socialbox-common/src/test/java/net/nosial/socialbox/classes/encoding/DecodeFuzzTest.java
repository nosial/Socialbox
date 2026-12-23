package net.nosial.socialbox.classes.encoding;

import net.nosial.socialbox.classes.protocol.Frames;
import net.nosial.socialbox.enums.FrameType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import net.nosial.socialbox.objects.sync.SyncRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.fail;

public class DecodeFuzzTest
{
    private static final long SEED = 0x5B1F022L;
    private static final int ROUNDS = 2_000;

    @Test
    public void testCapnpDecode()
    {
        Random random = new Random(SEED);
        UUID id = new UUID(1, 2);
        List<Object> valid = List.of(
                new MessageSummary(InboxMessageType.MAIL, PeerAddress.parse("alice@example.com"), "Subject", 1_700_000_000_000L, "Preview", 2, id, id, null, null),
                new SyncRecord(new byte[32], 3, 2, new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9}, 42));
        for(int round = 0; round < ROUNDS; round++)
        {
            Object seed = valid.get(round % valid.size());
            byte[] input = round % 5 == 0 ? bytes(random, random.nextInt(300)) : mutate(random, Capnp.encode(seed));
            Class<?> type = seed.getClass();
            refusesCleanly(round, IllegalArgumentException.class, () -> Capnp.decode(input, type, 64 * 1024));
        }
    }

    @Test
    public void testLengthPrefixedReader()
    {
        Random random = new Random(SEED + 1);
        byte[] valid = new LpWriter().str("socialbox").integer(7).lp(new byte[]{1, 2, 3}).lp(new byte[0]).toByteArray();
        for(int round = 0; round < ROUNDS; round++)
        {
            byte[] input = round % 3 == 0 ? bytes(random, random.nextInt(64)) : mutate(random, valid);
            int order = round;
            refusesCleanly(round, IllegalArgumentException.class, () ->
            {
                LpReader reader = new LpReader(input);
                for(int read = 0; reader.hasRemaining(); read++)
                {
                    switch((order + read) % 3)
                    {
                        case 0 -> reader.lp();
                        case 1 -> reader.str();
                        default -> reader.integer();
                    }
                }
            });
        }
    }

    @Test
    public void testFrames()
    {
        Random random = new Random(SEED + 2);
        byte[] valid = Frames.build(FrameType.ENVELOPE, new byte[]{1, 2, 3});
        for(int round = 0; round < ROUNDS; round++)
        {
            byte[] input = round % 2 == 0 ? bytes(random, random.nextInt(16)) : mutate(random, valid);
            refusesCleanly(round, IllegalArgumentException.class, () ->
            {
                Frames.type(input);
                Frames.payload(input);
            });
        }
    }

    private static void refusesCleanly(int round, Class<? extends Throwable> documented, Executable parse)
    {
        try
        {
            parse.execute();
        }
        catch(Throwable thrown)
        {
            if(!documented.isInstance(thrown))
            {
                fail(String.format("Round %d threw %s instead of %s", round, thrown, documented.getSimpleName()), thrown);
            }
        }
    }

    private static byte[] bytes(Random random, int length)
    {
        byte[] bytes = new byte[length];
        random.nextBytes(bytes);
        return bytes;
    }

    private static byte[] mutate(Random random, byte[] valid)
    {
        byte[] input = valid.clone();
        switch(random.nextInt(3))
        {
            case 0 ->
            {
                for(int flips = 1 + random.nextInt(4); flips > 0; flips--)
                {
                    int bit = random.nextInt(input.length * 8);
                    input[bit / 8] ^= (byte) (1 << (bit % 8));
                }
            }
            case 1 -> input = Arrays.copyOf(input, random.nextInt(input.length));
            default ->
            {
                int from = random.nextInt(input.length);
                int length = 1 + random.nextInt(input.length - from);
                byte[] longer = Arrays.copyOf(input, input.length + length);
                System.arraycopy(input, from, longer, input.length, length);
                input = longer;
            }
        }

        return input;
    }
}
