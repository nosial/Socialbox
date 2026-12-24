package net.nosial.socialbox.server.objects;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.protocol.TransportKey;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionRowTest
{
    @Test
    public void testKeysExpire()
    {
        long now = System.currentTimeMillis();
        SessionRow renewed = session(now);
        assertTrue(renewed.hasKeys());
        assertNotNull(renewed.getClientKey());
        renewed.dropKeys();
        assertFalse(renewed.hasKeys());
        assertExpired(renewed);

        assertExpired(session(now - ProtocolConstant.TRANSPORT_KEY_LIFETIME.getValue() - 1));
    }

    private static void assertExpired(SessionRow session)
    {
        assertEquals(StandardError.SESSION_EXPIRED, assertThrows(SocialboxException.class, session::getClientKey).getError());
        assertEquals(StandardError.SESSION_EXPIRED, assertThrows(SocialboxException.class, session::getServerKey).getError());
    }

    private static SessionRow session(long keysCreated)
    {
        return new SessionRow(UUID.randomUUID(), null, null, null, "test", "1", new TransportKey(0, new byte[32]), new TransportKey(0, new byte[32]), Set.of(), false,
                1, 1, 0, 10_000, 10_000, false, UUID.randomUUID(), null, keysCreated);
    }
}
