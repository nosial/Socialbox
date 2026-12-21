package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.objects.InformationField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ServerProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ConfigurationTest
{
    @AfterEach
    public void reset()
    {
        Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
    }

    @Test
    public void testYaml(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, """
                # A comment
                instance:
                  domain: example.org
                rate_limits:
                  scale: 2.5
                  exempt_networks:
                    - 10.0.0.0/8
                dns:
                  mocks:
                    example.org: "v=sb;host=localhost"
                """);
        Configuration.initialize(file);
        assertEquals("example.org", Configuration.getString("instance.domain"));
        assertEquals("2.5", Configuration.getString("rate_limits.scale"));
        assertEquals(List.of("10.0.0.0/8"), Configuration.getList("rate_limits.exempt_networks"));
        assertEquals(2.5, Configuration.getRateLimitsConfiguration().scale());
        assertEquals(1, Configuration.getRateLimitsConfiguration().exempt().size());
        assertEquals(20, Configuration.getInt("security.registrations_per_hour"));
        assertEquals("v=sb;host=localhost", Configuration.getDnsMocks().get("example.org"));
    }

    @Test
    public void testServerProfile(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, """
                instance:
                  domain: example.org
                  name: "Example"
                  url: "https://example.org"
                  accent_color: "teal"
                """);
        Configuration.initialize(file);
        assertEquals(List.of(new InformationField(InformationFieldName.DISPLAY_NAME, "Example", PrivacyState.PUBLIC),
                new InformationField(InformationFieldName.URL, "https://example.org", PrivacyState.PUBLIC),
                new InformationField(InformationFieldName.ACCENT_COLOR, "TEAL", PrivacyState.PUBLIC)), Configuration.getInstanceConfiguration().profile());

        Files.writeString(file, "instance:\n  domain: example.org\n  accent_color: \"mauve\"\n");
        Configuration.initialize(file);
        assertThrows(IllegalStateException.class, Configuration::getInstanceConfiguration);
    }

    @Test
    public void testBoardHost(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, """
                capabilities:
                  enabled: "boards"
                registration:
                  enabled: false
                boards:
                  remote_create: true
                chats:
                  remote_create: true
                """);
        Configuration.initialize(file);
        assertEquals(List.of(FunctionSet.CORE, FunctionSet.FILES, FunctionSet.BOARDS), Configuration.getCapabilitiesConfiguration().asList());
        assertFalse(Configuration.getLimitsConfiguration().getFlag(ServerProperty.REGISTRATION));
        assertTrue(Configuration.getLimitsConfiguration().getFlag(ServerProperty.BOARDS_REMOTE_CREATE));
        assertFalse(Configuration.getLimitsConfiguration().getFlag(ServerProperty.CHATS_REMOTE_CREATE));
        assertEquals(Boolean.TRUE, Configuration.getLimitsConfiguration().properties().get("boards_remote_create"));
    }

    @Test
    public void testClosedRegistration(@TempDir Path directory) throws IOException
    {
        assertRegistration(directory, "true", "everyone", true, false, false, true);
        assertRegistration(directory, "false", "everyone", false, true, true, true);
        assertRegistration(directory, "false", "administrators", false, true, false, true);
        assertRegistration(directory, "false", "operator", false, true, false, true);
        assertRegistration(directory, "false", "off", false, true, false, true);
        assertRegistration(directory, "false", "\"off\"", false, true, false, true);
        assertTrue(Configuration.getLimitsConfiguration().getFlag(ServerProperty.PRIVATE_SPACES));
    }

    private static void assertRegistration(Path directory, String enabled, String invitations, boolean open, boolean invited, boolean members, boolean imports)
            throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, "registration:\n  enabled: " + enabled + "\n  invitations: " + invitations + "\n");
        Configuration.initialize(file);
        assertEquals(open, Configuration.getLimitsConfiguration().getFlag(ServerProperty.REGISTRATION));
        assertEquals(invited, Configuration.getLimitsConfiguration().getFlag(ServerProperty.REGISTRATION_INVITATION));
        assertEquals(members, Configuration.getLimitsConfiguration().getFlag(ServerProperty.MEMBER_INVITATIONS));
        assertEquals(imports, Configuration.getLimitsConfiguration().getFlag(ServerProperty.IMPORTS));
    }
}
