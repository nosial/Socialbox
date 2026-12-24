package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.ProofOfWork;
import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.RecoveryCode;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class VerificationMethodsTest extends SocialboxTestCase
{
    @Test
    public void testProofOfWork()
    {
        SocialboxClient first = this.pending(TestServers.COFFEE);
        SocialboxClient second = this.pending(TestServers.COFFEE);
        int bits = bits(first);
        byte[] firstChallenge = ProofOfWork.registrationChallenge(TestServers.COFFEE, first.getSessionUuid());
        byte[] secondChallenge = ProofOfWork.registrationChallenge(TestServers.COFFEE, second.getSessionUuid());

        for(long wrong : new long[]{0, 1, -1, Long.MAX_VALUE, Long.MIN_VALUE})
        {
            if(!ProofOfWork.check(firstChallenge, wrong, bits))
            {
                assertError(StandardError.INCORRECT_ANSWER, () -> solve(first, wrong));
            }
        }

        long forFirst = ProofOfWork.solve(firstChallenge, bits);
        if(!ProofOfWork.check(secondChallenge, forFirst, bits))
        {
            assertError(StandardError.INCORRECT_ANSWER, () -> solve(second, forFirst));
        }

        solve(first, forFirst);
        assertFalse(first.getSessionState().flags().contains(SessionFlag.VER_PROOF_OF_WORK));
        assertTrue(second.getSessionState().flags().contains(SessionFlag.VER_PROOF_OF_WORK));
        assertCleanAnswer("solving twice", () -> solve(first, forFirst));
        assertTrue(first.completeChallenges(challengeHandler(null, null)).authenticated());
    }

    @Test
    public void testPasswordChallenge()
    {
        TestUser user = this.register("password", this.home);
        user.client().settings().setPassword("correct horse");
        SocialboxClient session = this.track(SocialboxClient.builder().identity(user.identity()).connect());
        assertTrue(session.getSessionState().flags().contains(SessionFlag.VER_PASSWORD));
        assertFalse(session.verification().passwordAuthentication("wrong horse"));
        assertTrue(session.getSessionState().flags().contains(SessionFlag.VER_PASSWORD));
        assertTrue(session.verification().passwordAuthentication("correct horse"));
        assertTrue(session.getSessionState().authenticated());
        assertRefusedOnce(() -> session.verification().passwordAuthentication("correct horse"));
        assertTrue(session.ping());
    }

    @Test
    public void testOtpCodeIsTakenOnce()
    {
        TestUser user = this.register("otp", this.remote);
        byte[] secret = otpSecret(user.client().settings().setOtp(null));
        SocialboxClient first = this.track(SocialboxClient.builder().identity(user.identity()).connect());
        SocialboxClient second = this.track(SocialboxClient.builder().identity(user.identity()).connect());
        String code = Totp.generate(secret);
        assertTrue(first.verification().otpAuthentication(code));
        assertFalse(second.verification().otpAuthentication(code));
        assertFalse(second.getSessionState().authenticated());
        assertTrue(second.verification().otpAuthentication(Totp.generate(secret, System.currentTimeMillis() / 1000L + Totp.PERIOD)));
        assertTrue(second.getSessionState().authenticated());
    }

    @Test
    public void testNothingPendingNothingToAnswer()
    {
        TestUser user = this.register("done", this.third);
        SocialboxClient anonymous = this.anonymous(this.third, TransportType.TCP);
        for(SocialboxClient caller : List.of(user.client(), anonymous))
        {
            assertCleanAnswer("a proof of work nobody asked for", () -> solve(caller, 0));
            assertRefusedOnce(() -> caller.verification().passwordAuthentication("anything"));
            assertRefusedOnce(() -> caller.verification().otpAuthentication("123456"));
            assertTrue(caller.ping());
        }

        assertTrue(user.client().getSessionState().authenticated());
    }

    private SocialboxClient pending(String domain)
    {
        return this.track(SocialboxClient.builder().identity(IdentityFile.generate(randomAddress("work", domain))).recoveryKey(RecoveryCode.generate().publicKey()).connect());
    }

    private static int bits(SocialboxClient client)
    {
        Challenge challenge = client.getSessionState().challenges().stream().filter(c -> c.flag() == SessionFlag.VER_PROOF_OF_WORK).findFirst()
                .orElseThrow(() -> new AssertionError("coffee.com asked for no proof of work"));
        return ((Number) challenge.parameters().get("bits")).intValue();
    }

    private static void solve(SocialboxClient client, long solution)
    {
        client.call(StandardMethod.VERIFICATION_SOLVE_PROOF_OF_WORK, Map.of("solution", solution), Boolean.class);
    }

    private static void assertRefusedOnce(org.junit.jupiter.api.function.Executable call)
    {
        SocialboxException e = assertThrows(SocialboxException.class, call);
        assertTrue(Set.of(StandardError.ALREADY_AUTHENTICATED, StandardError.METHOD_NOT_ALLOWED, StandardError.AUTHENTICATION_REQUIRED,
                StandardError.UNAUTHORIZED)
                .contains(e.getError()), e.getError() + " " + e.getMessage());
    }
}
