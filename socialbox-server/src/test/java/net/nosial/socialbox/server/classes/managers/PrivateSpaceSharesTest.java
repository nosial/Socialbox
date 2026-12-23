package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class PrivateSpaceSharesTest
{
    private static final ChatAddress CHAT = ChatAddress.parse("#" + "ab".repeat(32) + "@coffee.com");
    private static final ChatAddress OTHER = ChatAddress.parse("#" + "cd".repeat(32) + "@coffee.com");
    private static final long SHARE = 1 << 20;

    @Test
    public void testNetworkShare()
    {
        for(int i = 0; i < 4; i++)
        {
            PrivateSpaceManager.chargeNetwork(CHAT, "192.0.2.1", SHARE / 4, SHARE);
        }

        SocialboxException limited = assertThrows(SocialboxException.class, () -> PrivateSpaceManager.chargeNetwork(CHAT, "192.0.2.1", SHARE / 4, SHARE));
        assertEquals(StandardError.RATE_LIMITED, limited.getError());

        // Others in the space, other spaces and exempt networks go on
        assertDoesNotThrow(() -> PrivateSpaceManager.chargeNetwork(CHAT, "192.0.2.2", SHARE, SHARE));
        assertDoesNotThrow(() -> PrivateSpaceManager.chargeNetwork(OTHER, "192.0.2.1", SHARE, SHARE));
        assertDoesNotThrow(() -> PrivateSpaceManager.chargeNetwork(CHAT, null, SHARE * 8, SHARE));
    }
}
