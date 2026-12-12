package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class DirectChatTest
{
    private static final PeerAddress PEER = PeerAddress.parse("bob@teapot.com");

    private static byte[] key(int fill)
    {
        byte[] key = new byte[32];
        Arrays.fill(key, (byte) fill);
        return key;
    }

    private static DirectChat chat()
    {
        return new DirectChat(UUID.randomUUID(), PEER, List.of(new DirectChat.DirectKey(1, key(1))), DirectChat.ACTIVE, true, 0, null);
    }

    @Test
    public void testConcurrentRekeysConvergeInAnyOrder()
    {
        DirectChat base = chat();
        // 0xF0 is above 0x20 unsigned, though negative as a signed byte
        DirectChat alice = base.withKey(2, key(0xF0)).withKey(2, key(0x20));
        DirectChat bob = base.withKey(2, key(0x20)).withKey(2, key(0xF0));
        assertArrayEquals(key(0x20), alice.current().key());
        assertArrayEquals(key(0x20), bob.current().key());
        assertEquals(2, alice.current().epoch());
        assertEquals(2, alice.candidates(2).size());
    }

    @Test
    public void testEpochKeysAreBounded()
    {
        DirectChat chat = chat();
        for(int i = 0; i < 50; i++)
        {
            chat = chat.withKey(2, key(i + 10));
        }

        assertEquals(DirectChat.MAX_EPOCH_KEYS, chat.candidates(2).size());
        assertEquals(chat, chat.withKey(2, key(10)));
    }

    @Test
    public void testMergeKeepsEveryKeyAndTheFurtherState()
    {
        DirectChat base = chat();
        DirectChat rekeyed = base.withKey(2, key(5));
        DirectChat closed = base.withState(DirectChat.CLOSED);
        DirectChat merged = closed.merge(rekeyed);
        assertEquals(DirectChat.CLOSED, merged.state());
        assertArrayEquals(key(5), merged.key(2));
        assertEquals(DirectChat.CLOSED, rekeyed.merge(closed).state());
        assertEquals(DirectChat.ACTIVE, base.withState(DirectChat.PENDING).merge(base).state());
    }
}
