package net.nosial.socialbox.server.classes.transport;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

public class ErrorsTest
{
    private static final String SECRET = "jdbc:mariadb://db/socialbox password=hunter2";

    @Test
    public void testInternalFailuresStayInside()
    {
        for(Throwable failure : new Throwable[]{new NullPointerException(SECRET), new IllegalStateException(SECRET),
                new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, SECRET, Map.of("query", SECRET))})
        {
            TransportException transport = Errors.transport(failure);
            assertEquals(StandardError.SERVER_ERROR, transport.getError());
            assertEquals("Internal server error", transport.getMessage());
            assertNull(transport.getData());
        }

        for(Throwable failure : new Throwable[]{new NullPointerException(SECRET), new IllegalStateException(SECRET)})
        {
            SocialboxException rpc = Errors.rpc(failure);
            assertEquals(StandardError.INTERNAL_SERVER_ERROR, rpc.getError());
            assertEquals("Internal server error", rpc.getMessage());
            assertNull(rpc.getData());
        }
    }

    @Test
    public void testClientFailures()
    {
        assertEquals(StandardError.BAD_REQUEST, Errors.rpc(new IllegalArgumentException("bad")).getError());
        assertEquals(StandardError.CRYPTOGRAPHIC_ERROR, Errors.rpc(new CryptographyException("bad")).getError());
        assertEquals(StandardError.INVALID_SIGNATURE, Errors.rpc(new VerificationException(VerificationException.Reason.BAD_SIGNATURE, "bad")).getError());
        assertEquals(StandardError.ACCOUNT_LOG_INVALID, Errors.rpc(new VerificationException(VerificationException.Reason.LOG_FORKED, "bad")).getError());
        assertEquals(StandardError.STANDING_INVALID, Errors.rpc(new VerificationException(VerificationException.Reason.STANDING_INVALID, "bad")).getError());

        assertEquals(StandardError.RPC_BAD_REQUEST, Errors.transport(new IllegalArgumentException("bad")).getError());
        assertEquals(StandardError.RPC_BAD_REQUEST, Errors.transport(new CryptographyException("bad")).getError());
        assertEquals(StandardError.RPC_BAD_REQUEST, Errors.transport(new SocialboxException(StandardError.INVALID_SIGNATURE, "bad")).getError());
    }

    @Test
    public void testPassThrough()
    {
        SocialboxException forbidden = new SocialboxException(StandardError.FORBIDDEN, "not yours");
        assertSame(forbidden, Errors.rpc(forbidden));

        TransportException limited = Errors.transport(new SocialboxException(StandardError.RATE_LIMITED, "slow down",
                Map.of(SocialboxException.RETRY_AFTER, 7L)));
        assertEquals(StandardError.TOO_MANY_REQUESTS, limited.getError());
        assertEquals(7L, limited.getRetryAfter());

        TransportException refused = Errors.transport(new SocialboxException(StandardError.FORBIDDEN, "banned"));
        assertEquals(StandardError.HANDSHAKE_REFUSED, refused.getError());
        assertEquals(StandardError.FORBIDDEN, refused.getReason());

        TransportException transport = new TransportException(StandardError.SERVER_UNAVAILABLE, "busy");
        assertSame(transport, Errors.transport(transport));
        assertEquals(StandardError.RESOLUTION_FAILED, Errors.rpc(transport).getError());
    }
}
