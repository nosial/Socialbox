package net.nosial.socialbox.server.classes;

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
}
