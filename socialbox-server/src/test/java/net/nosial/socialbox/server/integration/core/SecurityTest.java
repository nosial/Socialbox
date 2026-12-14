package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.accounts.AccountState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SecurityTest extends SocialboxTestCase
{
    @Test
    public void testSecondFactorsCannotBeBypassedRemotely()
    {
        TestUser john = this.register("john", TestServers.COFFEE);
        assertTrue(john.client().settings().setPassword("correct horse battery staple"));

        SocialboxClient home = this.signIn(john.identity());
        SessionIdentity stolen = home.getSessionIdentity();
        assertFalse(home.getSessionState().authenticated());
        assertTrue(home.getSessionState().flags().contains(SessionFlag.LOG_SESSION));

        AccountState state = home.resolveAccountState(john.address());
        assertError(StandardError.AUTHENTICATION_REQUIRED, () -> home.settings().appendAccountLog(
                List.of(john.identity().addSession(state, stolen))));
        assertRefused(StandardError.SESSION_NOT_ACTIVE, () -> this.track(SocialboxClient.builder().session(stolen).server(TestServers.TEAPOT).connect()));

        home.completeChallenges(challengeHandler("correct horse battery staple", null));
        assertTrue(home.getSessionState().authenticated());
        assertTrue(this.track(SocialboxClient.builder().session(stolen).server(TestServers.TEAPOT).connect()).ping());
    }

    @Test
    public void testStolenSessionCannotChangeSecondFactors()
    {
        TestUser jane = this.register("jane", TestServers.COFFEE);
        SocialboxClient stolen = this.track(SocialboxClient.restore(jane.client().exportSession(false), null));
        assertError(StandardError.FORBIDDEN, () -> stolen.settings().setPassword("attacker password"));
        assertError(StandardError.FORBIDDEN, () -> stolen.settings().setOtp(null));

        assertTrue(jane.client().settings().setPassword("owner password"));
    }
}
