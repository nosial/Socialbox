package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.objects.SessionInfo;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RegistrationTest extends SocialboxTestCase
{
    @Test
    public void testRegistrationFlow()
    {
        IdentityFile identity = IdentityFile.generate(randomAddress("register", TestServers.COFFEE));
        SocialboxClient client = this.signIn(identity);

        SessionInfo state = client.getSessionInfo();
        assertFalse(state.authenticated());
        assertTrue(state.flags().contains(SessionFlag.REGISTRATION_REQUIRED));
        assertTrue(state.flags().contains(SessionFlag.VER_TERMS_OF_SERVICE));
        assertTrue(state.flags().contains(SessionFlag.SET_DISPLAY_NAME));
        for(Challenge challenge : state.challenges())
        {
            assertNotNull(challenge.method(), challenge.flag().name());
            assertNotNull(challenge.input().label(), challenge.flag().name());
        }

        assertError(StandardError.AUTHENTICATION_REQUIRED, () -> client.settings().listSessions());
        assertError(StandardError.AUTHENTICATION_REQUIRED, () -> client.sync().list(0, null));

        assertTrue(client.documents().getTermsOfService().content().contains("Terms of Service"));
        assertTrue(client.documents().acceptTermsOfService());
        assertTrue(client.documents().acceptPrivacyPolicy());
        assertTrue(client.documents().acceptCommunityGuidelines());
        assertTrue(client.settings().addInformationField(InformationFieldName.DISPLAY_NAME, DISPLAY_NAME, null));

        state = client.getSessionState();
        assertFalse(state.authenticated());
        assertEquals(List.of(SessionFlag.VER_PROOF_OF_WORK, SessionFlag.LOG_SESSION), state.challenges().stream().map(Challenge::flag).toList());
        state = client.completeChallenges(challengeHandler(null, null));
        assertTrue(state.authenticated());
        assertTrue(state.flags().isEmpty());
        assertTrue(state.challenges().isEmpty());
        assertEquals(DISPLAY_NAME, client.getSelf().information().getFirst().value());
    }

    @ParameterizedTest
    @EnumSource(value = TransportType.class, names = "HTTP3", mode = EnumSource.Mode.EXCLUDE)
    public void testRegistrationOverEveryTransport(TransportType transport)
    {
        for(String domain : TestServers.ALL)
        {
            TestUser user = this.register("transport", domain, transport);
            assertTrue(user.client().getSessionInfo().authenticated() || user.client().getSessionState().authenticated());
            assertEquals(user.address(), user.client().getSelf().address());
        }
    }

    @Test
    public void testParallelRegistration()
    {
        int users = 6 * TestServers.ALL.size();
        List<TestUser> registered = parallel(users, index -> this.register("parallel", TestServers.ALL.get(index % TestServers.ALL.size())));

        assertEquals(users, registered.stream().map(TestUser::address).distinct().count());
        parallel(users, index ->
        {
            TestUser user = registered.get(index);
            assertTrue(user.client().getSessionState().authenticated());
            assertEquals(user.address(), user.client().getSelf().address());
            return null;
        });
    }

    @Test
    public void testSignInWithKeyOnly()
    {
        TestUser user = this.register("keyonly", TestServers.COFFEE);
        SocialboxClient second = this.signIn(user.identity());
        assertTrue(second.getSessionInfo().flags().isEmpty());
        assertTrue(second.getSessionInfo().authenticated());
        assertEquals(2, second.settings().listSessions().size());
    }

    @Test
    public void testPasswordSecondFactor()
    {
        TestUser user = this.register("password", TestServers.COFFEE);
        assertTrue(user.client().settings().setPassword("correct horse battery staple"));

        SocialboxClient attacker = this.signIn(user.identity());
        assertFalse(attacker.getSessionInfo().authenticated());
        assertTrue(attacker.getSessionInfo().flags().contains(SessionFlag.VER_PASSWORD));
        assertError(StandardError.AUTHENTICATION_REQUIRED, () -> attacker.sync().list(0, null));
        assertFalse(attacker.verification().passwordAuthentication("wrong password"));
        assertFalse(attacker.getSessionState().authenticated());

        SocialboxClient owner = this.signIn(user.identity());
        assertTrue(owner.verification().passwordAuthentication("correct horse battery staple"));
        assertTrue(owner.getSessionState().authenticated());
    }

    @Test
    public void testOtpSecondFactor()
    {
        TestUser user = this.register("otp", TestServers.TEAPOT);
        assertTrue(user.client().settings().setPassword("hunter22"));
        assertError(StandardError.INCORRECT_ANSWER, () -> user.client().settings().setOtp(null));
        byte[] secret = otpSecret(user.client().settings().setOtp("hunter22"));

        SocialboxClient second = this.signIn(user.identity());
        assertTrue(second.getSessionInfo().flags().contains(SessionFlag.VER_OTP));
        assertTrue(second.getSessionInfo().flags().contains(SessionFlag.VER_PASSWORD));
        assertTrue(second.verification().passwordAuthentication("hunter22"));
        assertFalse(second.getSessionState().authenticated());
        assertFalse(second.verification().otpAuthentication("000000".equals(Totp.generate(secret)) ? "111111" : "000000"));
        String code = Totp.generate(secret);
        assertTrue(second.verification().otpAuthentication(code));
        assertTrue(second.getSessionState().authenticated());

        SocialboxClient replay = this.signIn(user.identity());
        assertTrue(replay.verification().passwordAuthentication("hunter22"));
        assertFalse(replay.verification().otpAuthentication(code));
        SocialboxClient third = this.track(SocialboxClient.builder().identity(user.identity()).challengeHandler(challengeHandler("hunter22", secret, 1))
                .connect());
        assertTrue(third.getSessionState().authenticated());
    }

    @Test
    public void testUsernameBelongsToItsAccountKey()
    {
        TestUser user = this.register("owner", TestServers.COFFEE);
        IdentityFile impostor = IdentityFile.generate(user.address());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> this.signIn(impostor));
    }

    @Test
    public void testReservedUsernames()
    {
        assertRefused(StandardError.USERNAME_RESERVED, () -> this.signIn(IdentityFile.generate(new PeerAddress("admin", TestServers.COFFEE))));
        assertRefused(StandardError.FORBIDDEN, () -> this.signIn(IdentityFile.generate(new PeerAddress("host", TestServers.COFFEE))));
    }
}
