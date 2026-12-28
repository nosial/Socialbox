package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.enums.SettingType;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.server.HostKeyEndorsement;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.enums.EndorsementRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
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
        assertEquals(20, Configuration.getInt("rate_limits.registrations_per_hour"));
        assertEquals("v=sb;host=localhost", Configuration.getDnsMocks().get("example.org"));
    }

    @Test
    public void testExampleHoldsEveryDefault()
    {
        Path example = Path.of("../docker/socialbox.example.yml");
        Map<String, Object> written = Configuration.read(example, new HashMap<>());
        Map<String, Object> defaults = Configuration.defaults();
        assertEquals(new TreeSet<>(defaults.keySet()), new TreeSet<>(written.keySet()));
        Configuration.initialize(Path.of("/nonexistent/socialbox.yml"), Map.of());
        Map<String, Object> expected = new TreeMap<>();
        defaults.keySet().forEach(key -> expected.put(key, Configuration.get(key)));
        Configuration.initialize(example, Map.of());
        expected.forEach((key, value) -> assertEquals(value, Configuration.get(key), key));
    }

    @Test
    public void testTestServersLoad()
    {
        for(String server : List.of("coffee", "teapot", "milk", "sugar"))
        {
            Configuration.initialize(Path.of("../docker/test/" + server + "/socialbox.yml"), Map.of("SB_RATE_LIMITS_HANDSHAKES_PER_MINUTE", "100000",
                    "SB_TEST_MALICIOUS", "true"));
            Configuration.loadAll();
            assertEquals(server + ".com", Configuration.getInstanceConfiguration().domain());
            assertEquals(1_000, Configuration.getFederationConfiguration().deliveryInterval());
            assertEquals(100_000, Configuration.getRateLimitsConfiguration().handshakesPerMinute());
        }
    }

    @Test
    public void testUnits(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, "updates:\n  retention: 2d\n  max_wait: 1500\nstore:\n  memory_budget: 64 mb\n  inline_max: 2048\naccounts:\n  session_lifetime: 1h\n");
        Configuration.initialize(file, Map.of("SB_CACHE_TTL", "90s", "SB_MANAGEMENT_ADMINISTRATORS", "a@example.org, b@example.org"));
        assertEquals(2 * 86_400_000L, Configuration.getUpdatesConfiguration().retention());
        assertEquals(1_500, Configuration.getUpdatesConfiguration().maxWait());
        assertEquals(64L * 1024 * 1024, Configuration.getStoreConfiguration().memoryBudget());
        assertEquals(2_048, Configuration.getStoreConfiguration().inlineMax());
        assertEquals(90_000, Configuration.getCacheConfiguration().ttl());
        assertEquals(List.of("a@example.org", "b@example.org"), Configuration.getList("management.administrators"));
        // A number outside its bounds moves to the nearest one
        assertEquals(ServerProperty.SESSION_LIFETIME.getMinimum(), Configuration.getLimitsConfiguration().get(ServerProperty.SESSION_LIFETIME));
        for(SettingType type : List.of(SettingType.TIME, SettingType.SIZE))
        {
            for(long value : new long[]{0, 1, 1_500, 4_096, 86_400_000, 1L << 40})
            {
                assertEquals(value, type.parse(type.format(value)), type.format(value));
            }
        }
    }

    @Test
    public void testMistakesAreRefusedTogether(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, """
                instance:
                  domian: example.org
                limits:
                  max_page: 100
                updates:
                  retention: 30MB
                store:
                  memory_budget: 5m
                cache:
                  enabled: maybe
                  max_size: lots
                database:
                  password: [ "secret" ]
                plugins:
                  example:
                    anything: goes
                """);
        IllegalStateException refused = assertThrows(IllegalStateException.class, () -> Configuration.initialize(file,
                Map.of("SB_TRANSPORT_PROT", "80", "SB_CACHE_TTL", "soon", "SB_UNRELATED", "x")));
        for(String name : List.of("instance.domian", "limits.max_page", "updates.retention", "store.memory_budget", "cache.enabled", "cache.max_size",
                "database.password", "SB_TRANSPORT_PROT", "SB_CACHE_TTL"))
        {
            assertTrue(refused.getMessage().contains(name + " "), name);
        }

        assertFalse(refused.getMessage().contains("plugins.example") || refused.getMessage().contains("UNRELATED") || refused.getMessage().contains("secret"));
        assertEquals(10, refused.getMessage().lines().count());

        Files.writeString(file, "plugins:\n  example:\n    anything: goes\n");
        Configuration.initialize(file, Map.of());
        assertEquals("goes", Configuration.getString("plugins.example.anything"));
    }

    @Test
    public void testSectionsRefuseUnknownNames(@TempDir Path directory) throws IOException
    {
        assertSectionRefused(directory, "capabilities:\n  enabled: \"board\"\n", Configuration::getCapabilitiesConfiguration);
        assertSectionRefused(directory, "bots:\n  features: [ \"teleport\" ]\n", Configuration::getBotsConfiguration);
        assertSectionRefused(directory, "registration:\n  invitations: \"friends\"\n", Configuration::getRegistrationConfiguration);
        assertSectionRefused(directory, "registration:\n  required_fields: [ \"SHOE_SIZE\" ]\n", Configuration::getRegistrationConfiguration);
        assertSectionRefused(directory, "store:\n  durability: \"mostly\"\n", Configuration::getStoreConfiguration);
        assertSectionRefused(directory, "transport:\n  tls_certificate: \"/etc/tls/chain.pem\"\n", Configuration::getTransportConfiguration);
        assertSectionRefused(directory, "transport:\n  trusted_proxies: [ \"10.0.0.0/99\" ]\n", Configuration::getTransportConfiguration);
        assertSectionRefused(directory, "documents:\n  path: \"/nonexistent/documents\"\n", Configuration::getDocumentsConfiguration);
    }

    @Test
    public void testPublishedTls(@TempDir Path directory) throws IOException
    {
        assertPublished(directory, "", false, 80);
        assertPublished(directory, "  port: 8080\n  public_tls: true\n", true, 443);
        assertPublished(directory, "  port: 8080\n  public_tls: true\n  public_port: 8443\n", true, 8443);
        assertPublished(directory, "  port: 8443\n  tls_certificate: \"/chain.pem\"\n  tls_private_key: \"/key.pem\"\n", true, 8443);
    }

    private static void assertPublished(Path directory, String settings, boolean tls, int port) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, "transport:\n  idle_timeout: 5m\n" + settings);
        Configuration.initialize(file, Map.of());
        assertEquals(tls, Configuration.getTransportConfiguration().isTlsPublished(), settings);
        assertEquals(port, Configuration.getTransportConfiguration().getPublishedPort(), settings);
    }

    private static void assertSectionRefused(Path directory, String yaml, Supplier<?> section) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, yaml);
        Configuration.initialize(file, Map.of());
        assertThrows(IllegalStateException.class, section::get, yaml);
    }

    @Test
    public void testEveryLimitHasItsOwnSetting()
    {
        List<String> keys = Stream.concat(Arrays.stream(ServerLimit.values()).map(ServerLimit::getKey),
                Arrays.stream(ServerProperty.values()).map(LimitsConfiguration::getKey).filter(Objects::nonNull)).toList();
        assertEquals(keys.size(), Set.copyOf(keys).size());
        assertTrue(Configuration.defaults().keySet().containsAll(keys));
        for(ServerLimit limit : ServerLimit.values())
        {
            assertTrue(limit.isWithinBounds(limit.getDefault()), limit.getName());
            assertEquals(limit.getDefault(), Configuration.getLimitsConfiguration().get(limit), limit.getName());
        }

        for(ServerProperty property : ServerProperty.values())
        {
            assertTrue(property.isWithinBounds(property.getDefault()), property.getName());
        }

        long idle = ProtocolConstant.DEVICE_IDLE.getValue();
        assertTrue(ServerProperty.SESSION_LIFETIME.getMinimum() >= idle && ServerLimit.CHATS_RELAY_RETENTION.getMinimum() >= idle);
        assertTrue(ProtocolConstant.MAX_FRAME_SIZE.getValue() / 2 > ProtocolConstant.MAX_CONTENT_SIZE.getValue());
    }

    @Test
    public void testHostKeyVouchesForTheOnesBefore(@TempDir Path directory) throws IOException
    {
        SigningKeyPair current = SigningKeyPair.generate();
        SigningKeyPair previous = SigningKeyPair.generate();
        Path file = directory.resolve("socialbox.yml");
        String keys = "cryptography:\n  host_private_key: \"%s\"\n  previous_host_private_keys: \"%s\"\n";
        Files.writeString(file, keys.formatted(current.toPrivateString(), previous.toPrivateString() + "/1700000000"));
        Configuration.initialize(file);
        List<HostKeyEndorsement> endorsements = Configuration.getCryptographyConfiguration().endorse("example.org");
        assertEquals(2, endorsements.size());
        assertTrue(endorsements.stream().allMatch(HostKeyEndorsement::verifySignature));
        assertTrue(endorsements.stream().anyMatch(endorsement -> endorsement.role() == EndorsementRole.FORMER && endorsement.until() == 1_700_000_000_000L &&
                endorsement.key().equals(previous.publicKey()) && endorsement.endorser().equals(current.publicKey())));
        assertTrue(endorsements.stream().anyMatch(endorsement -> endorsement.role() == EndorsementRole.SUCCESSOR &&
                endorsement.key().equals(current.publicKey()) && endorsement.endorser().equals(previous.publicKey())));

        Files.writeString(file, keys.formatted(current.toPrivateString(), String.join(",", Collections.nCopies(9, previous.toPrivateString() + "/1700000000"))));
        Configuration.initialize(file);
        endorsements = Configuration.getCryptographyConfiguration().endorse("example.org");
        assertEquals(9, endorsements.stream().filter(endorsement -> endorsement.role() == EndorsementRole.SUCCESSOR).count());
        assertEquals(ServerResolver.MAX_ENDORSEMENTS, endorsements.size(), "the oldest former ones are left out");

        Files.writeString(file, keys.formatted(current.toPrivateString(), String.join(",", Collections.nCopies(17, previous.toPrivateString() + "/1700000000"))));
        assertThrows(IllegalStateException.class, () ->
        {
            Configuration.initialize(file);
            Configuration.getCryptographyConfiguration();
        }, "clients refuse information with too many endorsements");

        Files.writeString(file, keys.formatted(current.toPrivateString(), previous.toPrivateString()));
        assertThrows(IllegalStateException.class, () ->
        {
            Configuration.initialize(file);
            Configuration.getCryptographyConfiguration();
        }, "a former key needs the time it was replaced");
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
