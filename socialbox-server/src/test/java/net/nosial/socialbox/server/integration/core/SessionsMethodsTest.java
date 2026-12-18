package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.SessionInfo;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionsMethodsTest extends SocialboxTestCase
{
    @Test
    public void testStateAndMethods()
    {
        TestUser user = this.register("state", this.home);
        SocialboxClient laptop = this.signIn(user.identity());
        SocialboxClient anonymous = this.anonymous(this.home, TransportType.TCP);

        SessionInfo phone = user.client().getSessionState();
        SessionInfo other = laptop.getSessionState();
        assertTrue(phone.authenticated());
        assertEquals(user.address(), phone.address());
        assertNotEquals(phone.sessionUuid(), other.sessionUuid());
        assertTrue(phone.expires() > phone.created());
        assertFalse(anonymous.getSessionState().authenticated());

        List<String> account = user.client().getAllowedMethodNames();
        List<String> stranger = anonymous.getAllowedMethodNames();
        assertTrue(account.contains(StandardMethod.SYNC_PUT.getName()));
        assertFalse(stranger.contains(StandardMethod.SYNC_PUT.getName()));
        assertTrue(stranger.contains(StandardMethod.PING.getName()));
        assertEquals(account.size(), account.stream().distinct().count(), "a method is listed twice");
        assertEquals(account, laptop.getAllowedMethodNames());
    }

    @Test
    public void testCloseEndsOnlyThisSession()
    {
        TestUser user = this.register("close", this.remote);
        SocialboxClient laptop = this.signIn(user.identity());
        SessionFile exported = laptop.exportSession(false);
        long devices = user.client().resolveAccountState(user.address()).countActiveSessions();

        laptop.closeSession();
        assertError(StandardError.SESSION_EXPIRED, () -> SocialboxClient.restore(exported, null));
        assertTrue(user.client().ping());
        user.client().invalidateOwnState();
        assertEquals(devices, user.client().resolveAccountState(user.address()).countActiveSessions());

        SocialboxClient anonymous = this.anonymous(this.remote, TransportType.TCP);
        anonymous.closeSession();
        assertTrue(this.anonymous(this.remote, TransportType.TCP).ping());
    }

    @Test
    public void testPushEndpoints()
    {
        TestUser user = this.register("push", this.third);
        for(String endpoint : List.of("http://push.example.com/wake", "https://user:secret@push.example.com/", "https://push.example.com/#fragment",
                "https://push.example.com/" + "a".repeat(4096), "javascript:alert(1)"))
        {
            assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> user.client().updates().setPush(endpoint));
        }

        user.client().updates().setPush(null);
        user.client().updates().setPush(null);
        assertTrue(user.client().ping());
        assertNoAccountRefusal(() -> this.anonymous(this.third, TransportType.TCP).updates().setPush("https://push.example.com/wake"));
    }

    @Test
    public void testRefillNeedsWork()
    {
        TestUser user = this.register("refill", this.fourth);
        SocialboxClient anonymous = this.anonymous(this.fourth, TransportType.HTTP);
        for(SocialboxClient caller : List.of(user.client(), anonymous))
        {
            for(long solution : new long[]{0, -1, Long.MAX_VALUE, Long.MIN_VALUE})
            {
                SocialboxException e = assertThrows(SocialboxException.class, () -> caller.call(StandardMethod.SESSIONS_REFILL,
                        Map.of("solution", solution), Boolean.class));
                assertTrue(e.getError() == StandardError.INCORRECT_ANSWER || e.getError() == StandardError.FORBIDDEN, e.getMessage());
            }

            assertTrue(caller.ping());
        }
    }
}
