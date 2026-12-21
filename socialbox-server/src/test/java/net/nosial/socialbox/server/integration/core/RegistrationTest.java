package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.DocumentType;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.objects.server.ServerDocument;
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

@Servers(openRegistration = true)
public class RegistrationTest extends SocialboxTestCase
{
    @Test
    public void testRegistrationFlow()
    {
        IdentityFile identity = IdentityFile.generate(randomAddress("register", this.home));
        SocialboxClient client = this.signIn(identity);

        SessionInfo state = client.getSessionInfo();
        assertFalse(state.authenticated());
        assertTrue(state.flags().contains(SessionFlag.REGISTRATION_REQUIRED));
        assertTrue(state.flags().contains(SessionFlag.VER_TERMS_OF_SERVICE));
        assertTrue(state.flags().contains(SessionFlag.SET_DISPLAY_NAME));
        for(Challenge challenge : state.challenges())
        {
            assertNotNull(challenge.method(), challenge.flag().name());
            assertNotNull(challenge.input().type(), challenge.flag().name());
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
        List<TestUser> registered = this.registerAcross("parallel", users);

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
        TestUser user = this.register("keyonly", this.home);
        SocialboxClient second = this.signIn(user.identity());
        assertTrue(second.getSessionInfo().flags().isEmpty());
        assertTrue(second.getSessionInfo().authenticated());
        assertEquals(2, second.settings().listSessions().size());
    }

    @Test
    public void testPasswordSecondFactor()
    {
        TestUser user = this.register("password", this.home);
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
        TestUser user = this.register("otp", this.remote);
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
        TestUser user = this.register("owner", this.home);
        IdentityFile impostor = IdentityFile.generate(user.address());
        assertRefused(StandardError.NAME_TAKEN, () -> this.signIn(impostor));
    }

    @Test
    public void testReservedUsernames()
    {
        assertRefused(StandardError.USERNAME_RESERVED, () -> this.signIn(IdentityFile.generate(new PeerAddress("admin", this.home))));
        assertRefused(StandardError.FORBIDDEN, () -> this.signIn(IdentityFile.generate(new PeerAddress("host", this.home))));
    }

    /**
     * The server's documents are readable before signing in, read the same to every caller and over every transport,
     * and accepting one again is harmless (core section 5.4).
     */
    @Test
    public void testDocuments()
    {
        SocialboxClient tcp = this.anonymous(this.home, TransportType.TCP);
        SocialboxClient http = this.anonymous(this.home, TransportType.HTTP);
        TestUser user = this.register("reader", this.home);
        SocialboxClient visitor = this.register("visitor", this.remote).client().forDomain(this.home);
        for(DocumentType type : DocumentType.values())
        {
            ServerDocument expected = document(tcp, type);
            assertNotNull(expected, type.name());
            assertEquals(type, expected.type());
            assertFalse(expected.content() == null || expected.content().isBlank(), type.name());
            for(SocialboxClient client : List.of(http, user.client(), visitor))
            {
                assertEquals(expected, document(client, type), type.name());
            }
        }

        for(int i = 0; i < 2; i++)
        {
            assertTrue(user.client().documents().acceptTermsOfService());
            assertTrue(user.client().documents().acceptPrivacyPolicy());
            assertTrue(user.client().documents().acceptCommunityGuidelines());
        }

        assertTrue(user.client().getSessionInfo().authenticated());
    }

    private static ServerDocument document(SocialboxClient client, DocumentType type)
    {
        return switch(type)
        {
            case TERMS_OF_SERVICE -> client.documents().getTermsOfService();
            case PRIVACY_POLICY -> client.documents().getPrivacyPolicy();
            case COMMUNITY_GUIDELINES -> client.documents().getCommunityGuidelines();
        };
    }
}
