package net.nosial.socialbox.client.abstracts;

import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatSubscription;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class SubscriptionMergeTest
{
    private static final ChatAddress CHAT = ChatAddress.parse("#" + "cd".repeat(32) + "@coffee.com");
    private static final byte[] NONCE = new byte[16];

    private static SpaceSecrets secrets(long epoch, int member, Integer admin)
    {
        byte[] adminSecret = null;
        if(admin != null)
        {
            adminSecret = new byte[32];
            adminSecret[0] = admin.byteValue();
        }

        byte[] memberSecret = new byte[32];
        memberSecret[0] = (byte) member;
        return new SpaceSecrets(epoch, memberSecret, adminSecret);
    }

    private static ChatSubscription subscription(long seq, byte[] owner, SpaceSecrets... secrets)
    {
        return new ChatSubscription(CHAT, 0, new AccountLogHead(seq, new byte[32]), NONCE, List.of(secrets), owner);
    }

    @Test
    public void testTwoDevicesKeepBothEpochsAndTheNewerHead()
    {
        // One device took epoch 2 and pinned head 5 while the other, still on epoch 1, writes an older head
        ChatSubscription stored = subscription(5, null, secrets(1, 1, null), secrets(2, 2, null));
        ChatSubscription written = subscription(3, null, secrets(1, 1, null));
        ChatSubscription merged = AbstractSpaceMethods.mergeSubscriptions(stored, written, false);
        assertEquals(2, merged.secrets().size());
        assertEquals(5, merged.logHead().seq());
    }

    @Test
    public void testAnEpochGainsOnlyItsAdministratorSecret()
    {
        ChatSubscription stored = subscription(1, null, secrets(1, 1, null));
        SpaceSecrets promoted = secrets(1, 1, 9);
        assertArrayEquals(promoted.admin(), AbstractSpaceMethods.mergeSubscriptions(stored, subscription(1, null, promoted), false).secrets().getFirst().admin());
        // Another member secret for a held epoch never replaces it
        SpaceSecrets swapped = secrets(1, 7, 9);
        assertArrayEquals(stored.secrets().getFirst().member(), AbstractSpaceMethods.mergeSubscriptions(stored, subscription(1, null, swapped), false)
                .secrets().getFirst().member());
    }

    @Test
    public void testOwnerSecretIsKeptUnlessDropped()
    {
        byte[] owner = new byte[32];
        ChatSubscription stored = subscription(1, owner, secrets(1, 1, null));
        assertArrayEquals(owner, AbstractSpaceMethods.mergeSubscriptions(stored, subscription(1, null, secrets(1, 1, null)), false).ownerSecret());
        assertNull(AbstractSpaceMethods.mergeSubscriptions(stored, subscription(1, null, secrets(1, 1, null)), true).ownerSecret());
    }
}
