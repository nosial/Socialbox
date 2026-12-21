package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.objects.SessionInfo;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(openRegistration = true)
public class PluginsTest extends SocialboxTestCase
{
    private static final String GREETING = "Hello from the test plugin";
    private static final String REFUSE = "plugin:refuse";
    private static final String REWRITE = "plugin:rewrite";
    private static final String CRASH = "plugin:crash";
    private static final String CRASH_MESSAGE = "test plugin crash secret";
    private static final String UNCHECKED_CLIENT = "plugin-test-unchecked";
    private static final String FLAG_PREFIX = "pluginflag";

    @Test
    public void testMethodHandlers()
    {
        TestUser user = this.register("plugins", this.home);
        SocialboxClient client = user.client();

        assertError(StandardError.FORBIDDEN, () -> client.settings().addInformationField(InformationFieldName.MIDDLE_NAME, REFUSE, null));
        assertFalse(hasField(client, InformationFieldName.MIDDLE_NAME));

        SocialboxException crash = assertThrows(SocialboxException.class,
                () -> client.settings().addInformationField(InformationFieldName.MIDDLE_NAME, CRASH, null));
        assertEquals(StandardError.INTERNAL_SERVER_ERROR, crash.getError());
        assertFalse(String.valueOf(crash.getMessage()).contains(CRASH_MESSAGE), crash.getMessage());
        assertFalse(hasField(client, InformationFieldName.MIDDLE_NAME));
        assertTrue(client.ping());

        assertTrue(client.settings().addInformationField(InformationFieldName.MIDDLE_NAME, REWRITE, null));
        assertEquals(GREETING, client.settings().getInformationField(InformationFieldName.MIDDLE_NAME).value());

        assertTrue(client.settings().addInformationField(InformationFieldName.LAST_NAME, "Plain", null));
        assertEquals("Plain", client.settings().getInformationField(InformationFieldName.LAST_NAME).value());

        SocialboxClient stranger = this.anonymous(this.home, TransportType.TCP);
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> stranger.settings().addInformationField(InformationFieldName.MIDDLE_NAME, REFUSE, null));
    }

    @Test
    public void testUncheckedHandlers()
    {
        SocialboxClient refused = this.track(SocialboxClient.builder().server(this.home).client(UNCHECKED_CLIENT, "1.0").connect());
        SocialboxClient ordinary = this.anonymous(this.home, TransportType.TCP);

        assertError(StandardError.METHOD_NOT_ALLOWED, () -> ordinary.settings().listSessions());
        assertError(StandardError.FORBIDDEN, () -> refused.settings().listSessions());

        assertNotNull(ordinary.getServerInfo());
        assertError(StandardError.FORBIDDEN, refused::getServerInfo);

        assertTrue(refused.ping());
    }

    @Test
    public void testSessionFlagsAndChallenges()
    {
        IdentityFile identity = IdentityFile.generate(randomAddress(FLAG_PREFIX, this.home));
        SocialboxClient client = this.signIn(identity);

        SessionInfo state = client.getSessionInfo();
        assertFalse(state.authenticated());
        assertTrue(state.flags().contains(SessionFlag.SET_FIRST_NAME));
        Challenge challenge = state.challenges().stream().filter(c -> c.flag() == SessionFlag.SET_FIRST_NAME).findFirst().orElseThrow();
        assertEquals(GREETING, challenge.input().url());
        assertEquals("settingsAddInformationField", challenge.method());
        assertEquals(InformationFieldName.FIRST_NAME.getName(), challenge.parameters().get("field"));

        assertTrue(client.documents().acceptTermsOfService());
        assertTrue(client.documents().acceptPrivacyPolicy());
        assertTrue(client.documents().acceptCommunityGuidelines());
        assertTrue(client.settings().addInformationField(InformationFieldName.DISPLAY_NAME, DISPLAY_NAME, null));

        state = client.getSessionState();
        assertTrue(state.flags().contains(SessionFlag.SET_FIRST_NAME));
        assertFalse(state.authenticated());
        assertError(StandardError.AUTHENTICATION_REQUIRED, () -> client.settings().listSessions());

        assertTrue(client.settings().addInformationField(InformationFieldName.FIRST_NAME, "Plugin", null));
        state = client.completeChallenges(challengeHandler(null, null));
        assertTrue(state.authenticated());
        assertTrue(state.flags().isEmpty());

        SocialboxClient second = this.signIn(identity);
        assertTrue(second.getSessionInfo().authenticated());
        assertFalse(second.getSessionInfo().flags().contains(SessionFlag.SET_FIRST_NAME));
    }

    @Test
    public void testOrdinaryRegistrationUnaffected()
    {
        IdentityFile identity = IdentityFile.generate(randomAddress("plainreg", this.home));
        SocialboxClient client = this.signIn(identity);
        assertFalse(client.getSessionInfo().flags().contains(SessionFlag.SET_FIRST_NAME));
    }

    private static boolean hasField(SocialboxClient client, InformationFieldName name)
    {
        List<InformationField> fields = client.settings().listInformationFields();
        return fields.stream().anyMatch(field -> field.name() == name);
    }
}
