package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SecurityTest extends SocialboxTestCase
{
    @Test
    public void testSecondFactorsCannotBeBypassedRemotely()
    {
        TestUser john = this.register("john", this.home);
        assertTrue(john.client().settings().setPassword("correct horse battery staple"));

        SocialboxClient home = this.signIn(john.identity());
        SessionIdentity stolen = home.getSessionIdentity();
        assertFalse(home.getSessionState().authenticated());
        assertTrue(home.getSessionState().flags().contains(SessionFlag.LOG_SESSION));

        AccountState state = home.resolveAccountState(john.address());
        assertError(StandardError.AUTHENTICATION_REQUIRED, () -> home.settings().appendAccountLog(
                List.of(john.identity().addSession(state, stolen))));
        assertRefused(StandardError.STANDING_INVALID, () -> this.track(SocialboxClient.builder().session(stolen).server(this.remote).connect()));

        home.completeChallenges(challengeHandler("correct horse battery staple", null));
        assertTrue(home.getSessionState().authenticated());
        assertTrue(this.track(SocialboxClient.builder().session(stolen).server(this.remote).connect()).ping());
    }

    @Test
    public void testStolenSessionCannotChangeSecondFactors()
    {
        TestUser jane = this.register("jane", this.home);
        SocialboxClient stolen = this.track(SocialboxClient.restore(jane.client().exportSession(false), null));
        TypedKey attacker = SigningKeyPair.generate().publicKey();
        assertError(StandardError.FORBIDDEN, () -> stolen.call("settingsSetPassword", AbstractMethods.parameters("password", attacker), 0));
        assertError(StandardError.UNAUTHORIZED, () -> stolen.settings().setPassword("attacker password"));
        assertError(StandardError.FORBIDDEN, () -> stolen.settings().setOtp(null));

        assertTrue(this.signIn(jane.identity()).settings().setPassword("owner password"));
    }
}
