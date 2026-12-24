package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.SessionInfo;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionRenewalTest extends SocialboxTestCase
{
    @Test
    public void testRenewalSkipsNoSecondFactor()
    {
        TestUser user = this.register("factor", this.home);
        user.client().settings().setPassword("a password");
        SocialboxClient waiting = this.signIn(user.identity());
        SessionInfo before = waiting.getSessionState();
        assertTrue(before.flags().contains(SessionFlag.VER_PASSWORD));

        SessionInfo after = this.track(SocialboxClient.restore(waiting.exportSession(false), null)).getSessionState();
        assertFalse(after.authenticated());
        assertEquals(before.flags(), after.flags());
        assertEquals(before.created(), after.created());
        assertNotEquals(before.sessionUuid(), after.sessionUuid());
    }

    @Test
    public void testRenewalAtAnotherServer()
    {
        TestUser user = this.register("abroad", this.home);
        SocialboxClient remote = this.track(SocialboxClient.builder().session(user.client().getSessionIdentity()).server(this.remote).connect());
        SocialboxClient renewed = this.track(SocialboxClient.restore(remote.exportSession(false), null));
        assertTrue(renewed.getSessionInfo().authenticated());
        assertError(StandardError.SESSION_EXPIRED, remote::ping);
        assertTrue(renewed.ping());
    }

    @Test
    public void testRevokedSessionCannotRenew()
    {
        TestUser user = this.register("gone", this.home);
        SocialboxClient phone = this.signIn(user.identity());
        SessionFile file = phone.exportSession(false);
        user.client().revokeSession(user.identity(), phone.getIdentityKeyPair().publicKey());
        assertError(StandardError.SESSION_EXPIRED, () -> SocialboxClient.restore(file, null));
        assertError(StandardError.SESSION_EXPIRED, phone::ping);
        assertError(StandardError.SESSION_EXPIRED, phone::ping);
    }
}
