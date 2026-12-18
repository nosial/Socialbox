package net.nosial.socialbox.server.classes;

import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.server.classes.configuration.BotsConfiguration;
import net.nosial.socialbox.server.classes.configuration.ManagementConfiguration;
import net.nosial.socialbox.server.classes.configuration.P2pConfiguration;
import net.nosial.socialbox.server.classes.configuration.AuthenticationConfiguration;
import net.nosial.socialbox.server.classes.configuration.CacheConfiguration;
import net.nosial.socialbox.server.classes.configuration.CryptographyConfiguration;
import net.nosial.socialbox.server.classes.configuration.DatabaseConfiguration;
import net.nosial.socialbox.server.classes.configuration.DnsConfiguration;
import net.nosial.socialbox.server.classes.configuration.EventsConfiguration;
import net.nosial.socialbox.server.classes.configuration.CapabilitiesConfiguration;
import net.nosial.socialbox.server.classes.configuration.FilesConfiguration;
import net.nosial.socialbox.server.classes.configuration.InboxConfiguration;
import net.nosial.socialbox.server.classes.configuration.FederationConfiguration;
import net.nosial.socialbox.server.classes.configuration.InstanceConfiguration;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.classes.configuration.NotificationsConfiguration;
import net.nosial.socialbox.server.classes.configuration.PicturesConfiguration;
import net.nosial.socialbox.server.classes.configuration.PluginsConfiguration;
import net.nosial.socialbox.server.classes.configuration.PoliciesConfiguration;
import net.nosial.socialbox.server.classes.configuration.RateLimitsConfiguration;
import net.nosial.socialbox.server.classes.configuration.RegistrationConfiguration;
import net.nosial.socialbox.server.classes.configuration.StoreConfiguration;
import net.nosial.socialbox.server.classes.configuration.TransportConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

public final class Configuration
{
    private static final Logger log = LoggerFactory.getLogger(Configuration.class);

    public static final String CONFIG_PATH_ENVIRONMENT = "SB_CONFIG";
    public static final String DEFAULT_CONFIG_PATH = "/etc/socialbox/socialbox.yml";
    private static final List<Section<?>> SECTIONS = new ArrayList<>();
    private static final Section<InstanceConfiguration> INSTANCE = new Section<>(InstanceConfiguration::load);
    private static final Section<TransportConfiguration> TRANSPORT = new Section<>(TransportConfiguration::load);
    private static final Section<CryptographyConfiguration> CRYPTOGRAPHY = new Section<>(CryptographyConfiguration::load);
    private static final Section<DatabaseConfiguration> DATABASE = new Section<>(DatabaseConfiguration::load);
    private static final Section<CacheConfiguration> CACHE = new Section<>(CacheConfiguration::load);
    private static final Section<RegistrationConfiguration> REGISTRATION = new Section<>(RegistrationConfiguration::load);
    private static final Section<AuthenticationConfiguration> AUTHENTICATION = new Section<>(AuthenticationConfiguration::load);
    private static final Section<PoliciesConfiguration> POLICIES = new Section<>(PoliciesConfiguration::load);
    private static final Section<LimitsConfiguration> LIMITS = new Section<>(LimitsConfiguration::load);
    private static final Section<RateLimitsConfiguration> RATE_LIMITS = new Section<>(RateLimitsConfiguration::load);
    private static final Section<DnsConfiguration> DNS = new Section<>(DnsConfiguration::load);
    private static final Section<EventsConfiguration> EVENTS = new Section<>(EventsConfiguration::load);
    private static final Section<StoreConfiguration> STORE = new Section<>(StoreConfiguration::load);
    private static final Section<FederationConfiguration> FEDERATION = new Section<>(FederationConfiguration::load);
    private static final Section<CapabilitiesConfiguration> CAPABILITIES = new Section<>(CapabilitiesConfiguration::load);
    private static final Section<FilesConfiguration> FILES = new Section<>(FilesConfiguration::load);
    private static final Section<PicturesConfiguration> PICTURES = new Section<>(PicturesConfiguration::load);
    private static final Section<InboxConfiguration> INBOX = new Section<>(InboxConfiguration::load);
    private static final Section<BotsConfiguration> BOTS = new Section<>(BotsConfiguration::load);
    private static final Section<ManagementConfiguration> MANAGEMENT = new Section<>(ManagementConfiguration::load);
    private static final Section<P2pConfiguration> P2P = new Section<>(P2pConfiguration::load);
    private static final Section<NotificationsConfiguration> NOTIFICATIONS = new Section<>(NotificationsConfiguration::load);
    private static final Section<PluginsConfiguration> PLUGINS = new Section<>(PluginsConfiguration::load);

    private static volatile Map<String, Object> values = Map.of();
    private static volatile Map<String, String> dnsMocks = Map.of();
    private static volatile boolean initialized;

    /**
     * Loads the configuration from the file named by {@value #CONFIG_PATH_ENVIRONMENT} (or the default path).
     */
    public static synchronized void initialize()
    {
        String path = System.getenv(CONFIG_PATH_ENVIRONMENT);
        initialize(Path.of(path == null || path.isBlank() ? DEFAULT_CONFIG_PATH : path));
    }

    /**
     * Loads the configuration from a file; a missing file leaves the defaults and environment overrides.
     *
     * @param path The configuration file.
     */
    public static synchronized void initialize(Path path)
    {
        Map<String, Object> loaded = new TreeMap<>();
        Map<String, String> mocks = new LinkedHashMap<>();
        registerDefaults(loaded);

        if(Files.isRegularFile(path))
        {
            try
            {
                // YAML (JSON is a subset of it, so a .json file reads too)
                Map<String, Object> file = new YAMLMapper().readValue(Files.readAllBytes(path),
                        new TypeReference<>() {});
                if(file != null)
                {
                    flatten("", file, loaded, mocks);
                }
            }
            catch(IOException e)
            {
                throw new IllegalStateException("Failed to read the configuration file " + path, e);
            }
        }
        else
        {
            log.warn("Configuration file {} not found, using defaults and environment variables", path);
        }

        for(String key : loaded.keySet().toArray(String[]::new))
        {
            String environment = System.getenv("SB_" + key.replace('.', '_').toUpperCase(Locale.ROOT));
            if(environment != null)
            {
                loaded.put(key, environment);
            }
        }

        for(Map.Entry<String, String> environment : System.getenv().entrySet())
        {
            if(environment.getKey().startsWith("SB_DNS_MOCK_"))
            {
                String[] mock = environment.getValue().trim().split("\\s+", 2);
                if(mock.length == 2)
                {
                    mocks.put(mock[0], mock[1]);
                }
            }
        }

        values = Collections.unmodifiableMap(loaded);
        dnsMocks = Collections.unmodifiableMap(mocks);
        SECTIONS.forEach(Section::reset);
        initialized = true;
    }

    /**
     * Flattens a nested configuration section into dotted property keys and stores non-null leaf values.
     * The {@code dns.mocks} section is handled specially by copying its entries into the DNS mocks map
     * instead of adding them to the loaded settings.
     *
     * @param prefix The key prefix to prepend to entries in this section, or an empty string for root entries.
     * @param section The nested configuration section to flatten.
     * @param loaded The destination map for flattened configuration values.
     * @param mocks The destination map for DNS mock entries.
     */
    private static void flatten(String prefix, Map<?, ?> section, Map<String, Object> loaded, Map<String, String> mocks)
    {
        for(Map.Entry<?, ?> value : section.entrySet())
        {
            String key = prefix.isEmpty() ? String.valueOf(value.getKey()) : prefix + "." + value.getKey();
            if(key.equals("dns.mocks") && value.getValue() instanceof Map<?, ?> fileMocks)
            {
                fileMocks.forEach((domain, txt) -> mocks.put(String.valueOf(domain), String.valueOf(txt)));
            }
            else if(value.getValue() instanceof Map<?, ?> nested)
            {
                flatten(key, nested, loaded, mocks);
            }
            else if(value.getValue() != null)
            {
                loaded.put(key, value.getValue());
            }
        }
    }

    /**
     * Registers every setting with its default value.
     *
     * @param defaults The map to fill.
     */
    private static void registerDefaults(Map<String, Object> defaults)
    {
        defaults.put("instance.domain", "");
        defaults.put("instance.name", "Socialbox");
        defaults.put("instance.display_internal_errors", false);
        defaults.put("instance.picture", "");

        defaults.put("transport.bind_address", "0.0.0.0");
        defaults.put("transport.port", 0);
        defaults.put("transport.public_host", "");
        defaults.put("transport.public_port", 0);
        defaults.put("transport.tcp_enabled", true);
        defaults.put("transport.websocket_enabled", true);
        defaults.put("transport.http_enabled", true);
        defaults.put("transport.h3_enabled", true);
        defaults.put("transport.tls_certificate", "");
        defaults.put("transport.tls_private_key", "");
        defaults.put("transport.max_connections", 65536);
        defaults.put("transport.max_connections_per_address", 64);
        defaults.put("transport.max_in_flight", 64);
        defaults.put("transport.sniff_timeout", 10);
        defaults.put("transport.idle_timeout", 300);
        defaults.put("transport.write_stall_timeout", 30);
        defaults.put("transport.handshakes_per_minute", 1200);
        defaults.put("transport.max_requests", 4096);
        defaults.put("transport.max_connections_per_peer", 20000);
        defaults.put("transport.admission_wait", 2_000);

        defaults.put("cryptography.host_private_key", "");
        defaults.put("cryptography.host_key_expires", 0);
        defaults.put("cryptography.additional_host_keys", "");
        defaults.put("cryptography.previous_host_private_keys", "");

        defaults.put("database.host", "127.0.0.1");
        defaults.put("database.port", 3306);
        defaults.put("database.username", "socialbox");
        defaults.put("database.password", "socialbox");
        defaults.put("database.name", "socialbox");
        defaults.put("database.pool_size", 64);
        defaults.put("database.connection_timeout", 5_000);

        defaults.put("cache.enabled", true);
        defaults.put("cache.ttl", 300);
        defaults.put("cache.max_size", 100_000);

        defaults.put("registration.enabled", true);
        defaults.put("registration.accept_terms_of_service", true);
        defaults.put("registration.accept_privacy_policy", true);
        defaults.put("registration.accept_community_guidelines", true);
        defaults.put("registration.required_fields", "DISPLAY_NAME");
        defaults.put("registration.password_required", false);
        defaults.put("registration.otp_required", false);
        defaults.put("registration.pending_timeout", 120);

        defaults.put("authentication.enabled", true);
        defaults.put("authentication.max_sessions", 64);

        defaults.put("policies.session_inactivity", 86400);
        defaults.put("policies.remote_activity_renews", false);
        defaults.put("policies.action_time_window", 300);

        defaults.putAll(LimitsConfiguration.defaults());

        defaults.put("store.path", "/var/lib/socialbox/store");
        defaults.put("store.memory_budget", 256L * 1024 * 1024);
        defaults.put("store.inline_max", 4096);
        defaults.put("store.durability", "group");
        defaults.put("store.commit_delay", 2);
        defaults.put("store.snapshot_interval", 600_000);

        defaults.put("events.retention", 1209600);
        defaults.put("events.max_wait", 25);

        defaults.put("dns.server", "");

        defaults.put("federation.allow_private_addresses", false);
        defaults.put("federation.max_clients", 1024);
        defaults.put("federation.client_idle_timeout", 600);
        defaults.put("federation.connections_per_peer", 4);
        defaults.put("federation.max_calls_per_peer", 192);
        defaults.put("federation.call_wait", 10_000);
        defaults.put("federation.outbound_per_minute", 120_000);
        defaults.put("federation.standing_cache", 30_000);
        defaults.put("federation.max_remote_log_entries", 100_000);
        defaults.put("federation.replay_per_minute", 20_000);

        defaults.put("capabilities.enabled", "all");

        defaults.put("boards.remote_create", false);
        defaults.put("chats.remote_create", false);
        defaults.put("rate_limits.scale", 1.0);
        defaults.put("inbox.invitations_per_pair_per_day", 20);
        defaults.put("security.anonymous_sessions_per_hour", 600);
        defaults.put("security.pow_bits", 0);
        defaults.put("security.registrations_per_hour", 20);
        defaults.put("security.remote_sessions_per_minute", 120);
        defaults.put("inbox.notifications_per_pair_per_day", 500);
        defaults.put("rate_limits.read_per_minute", 6000);
        defaults.put("rate_limits.write_per_minute", 1200);
        defaults.put("rate_limits.fanout_per_minute", 3000);
        defaults.put("rate_limits.anonymous_per_minute", 1200);
        defaults.put("rate_limits.trusted_proxies", List.of());
        defaults.put("rate_limits.peer_scale", 200);
        defaults.put("rate_limits.refill_bits", 20);
        defaults.put("rate_limits.refills", 4);
        defaults.put("push.enabled", true);
        defaults.put("push.min_interval", 30_000);
        defaults.put("reports.recipients", List.of());
        defaults.put("reports.per_domain", 3);
        defaults.put("reports.ofd.endpoint", "");
        defaults.put("reports.ofd.token", "");
        defaults.put("bots.max_per_account", 10);
        defaults.put("bots.features", "all");
        defaults.put("bots.rate_scale", 2.0);
        defaults.put("bots.remote_rate_scale", 1.0);
        defaults.put("bots.accept_remote", true);
        defaults.put("management.administrators", List.of());
        defaults.put("management.require_password", true);
        defaults.put("management.require_otp", true);
        defaults.put("p2p.stun_urls", List.of());
        defaults.put("p2p.turn_urls", List.of());
        defaults.put("p2p.turn_secret", "");
        defaults.put("p2p.turn_api_url", "");
        defaults.put("p2p.turn_api_token", "");
        defaults.put("p2p.turn_ttl", 3_600_000L);
        defaults.put("p2p.mailbox_max", 256);
        defaults.put("p2p.max_call_sessions_per_network", 8);
        defaults.put("p2p.max_call_sessions_per_account", 4);
        defaults.put("rate_limits.exempt_networks", List.of("127.0.0.0/8", "::1/128"));
        defaults.put("maintenance.interval", 600_000L);
        defaults.put("files.storage_path", "/var/lib/socialbox/files");
        defaults.put("files.max_transfers_per_address", 32);
        defaults.put("files.access_cache_ttl", 5000);
        defaults.put("files.max_uploads_per_minute", 300);

        defaults.put("pictures.enabled", true);
        defaults.put("pictures.djxl_path", "/usr/bin/djxl");
        defaults.put("pictures.prlimit_path", "/usr/bin/prlimit");
        defaults.put("pictures.work_path", "/var/lib/socialbox/pictures");
        defaults.put("pictures.max_decodes", 2);
        defaults.put("pictures.decode_timeout", 10_000);
        defaults.put("pictures.decode_memory", 384L * 1024 * 1024);

        defaults.put("inbox.delivery_interval", 5000);
        defaults.put("inbox.max_domains_in_flight", 64);
        defaults.put("inbox.inbound_per_domain_per_minute", 60000);
        defaults.put("inbox.inbound_per_pair_per_hour", 600);
        defaults.put("inbox.inbound_bytes_per_pair_per_day", 256L * 1024 * 1024);
        defaults.put("inbox.requests_per_sender_per_day", 50);
        defaults.put("inbox.requests_per_pair_per_day", 3);
        defaults.put("inbox.max_origin_share", 25);
        defaults.put("inbox.tombstone_retention", 1209600000L);

        defaults.put("notifications.interval", 5000);
        defaults.put("notifications.max_domains_in_flight", 32);

        defaults.put("plugins.directory", "/opt/socialbox/plugins");
        defaults.put("plugins.enabled", List.of());
    }

    /**
     * Returns a raw setting.
     *
     * @param key The setting, {@code section.key}.
     * @return The value, may be null.
     */
    public static Object get(String key)
    {
        if(!initialized)
        {
            initialize();
        }

        return values.get(key);
    }

    /**
     * Returns a string setting.
     *
     * @param key The setting.
     * @return The value, empty if unset.
     */
    public static String getString(String key)
    {
        Object value = get(key);
        return value == null ? "" : String.valueOf(value).trim();
    }

    /**
     * Returns an integer setting.
     *
     * @param key The setting.
     * @return The value.
     */
    public static int getInt(String key)
    {
        return (int) getLong(key);
    }

    /**
     * Returns a long setting.
     *
     * @param key The setting.
     * @return The value, 0 if unset or invalid.
     */
    public static long getLong(String key)
    {
        Object value = get(key);
        if(value instanceof Number number)
        {
            return number.longValue();
        }

        try
        {
            return Long.parseLong(getString(key));
        }
        catch(NumberFormatException e)
        {
            return 0;
        }
    }

    /**
     * Returns a list setting, given as a list or a comma separated string.
     *
     * @param key The setting.
     * @return The values.
     */
    public static List<String> getList(String key)
    {
        Object value = get(key);
        if(value instanceof Collection<?> list)
        {
            return list.stream().map(String::valueOf).toList();
        }

        return value == null ? List.of() : Arrays.stream(String.valueOf(value).split(",")).map(String::strip)
                .filter(text -> !text.isEmpty()).toList();
    }

    /**
     * Returns a boolean setting ("true", "1", "yes" and "on" are true).
     *
     * @param key The setting.
     * @return The value.
     */
    public static boolean getBoolean(String key)
    {
        Object value = get(key);
        if(value instanceof Boolean bool)
        {
            return bool;
        }

        String text = getString(key).toLowerCase(Locale.ROOT);
        return text.equals("true") || text.equals("1") || text.equals("yes") || text.equals("on");
    }

    /**
     * Returns the configured DNS mocks (domain to TXT record).
     *
     * @return The DNS mocks.
     */
    public static Map<String, String> getDnsMocks()
    {
        if(!initialized)
        {
            initialize();
        }

        return dnsMocks;
    }

    /**
     * Returns the {@code instance} section.
     *
     * @return The section.
     */
    public static InstanceConfiguration getInstanceConfiguration()
    {
        return INSTANCE.get();
    }

    /**
     * Returns the {@code transport} section.
     *
     * @return The section.
     */
    public static TransportConfiguration getTransportConfiguration()
    {
        return TRANSPORT.get();
    }

    /**
     * Returns the {@code cryptography} section.
     *
     * @return The section.
     */
    public static CryptographyConfiguration getCryptographyConfiguration()
    {
        return CRYPTOGRAPHY.get();
    }

    /**
     * Returns the {@code database} section.
     *
     * @return The section.
     */
    public static DatabaseConfiguration getDatabaseConfiguration()
    {
        return DATABASE.get();
    }

    /**
     * Returns the {@code cache} section.
     *
     * @return The section.
     */
    public static CacheConfiguration getCacheConfiguration()
    {
        return CACHE.get();
    }

    /**
     * Returns the {@code registration} section.
     *
     * @return The section.
     */
    public static RegistrationConfiguration getRegistrationConfiguration()
    {
        return REGISTRATION.get();
    }

    /**
     * Returns the {@code authentication} section.
     *
     * @return The section.
     */
    public static AuthenticationConfiguration getAuthenticationConfiguration()
    {
        return AUTHENTICATION.get();
    }

    /**
     * Returns the {@code limits} section.
     *
     * @return The section.
     */
    public static LimitsConfiguration getLimitsConfiguration()
    {
        return LIMITS.get();
    }

    /**
     * Returns the {@code policies} section.
     *
     * @return The section.
     */
    public static PoliciesConfiguration getPoliciesConfiguration()
    {
        return POLICIES.get();
    }

    /**
     * Returns the {@code rate_limits} section. The exempt networks ({@code rate_limits.exempt_networks}) are not held
     * to limits counted by network address (handshakes, and limits of anonymous callers), such as loopback, a reverse
     * proxy, or a test bench; per session and per account limits still apply.
     *
     * @return The section.
     */
    public static RateLimitsConfiguration getRateLimitsConfiguration()
    {
        return RATE_LIMITS.get();
    }

    /**
     * Returns the {@code dns} section.
     *
     * @return The section.
     */
    public static DnsConfiguration getDnsConfiguration()
    {
        return DNS.get();
    }

    /**
     * Returns the {@code store} section.
     *
     * @return The section.
     */
    public static StoreConfiguration getStoreConfiguration()
    {
        return STORE.get();
    }

    /**
     * Returns the {@code events} section.
     *
     * @return The section.
     */
    public static EventsConfiguration getEventsConfiguration()
    {
        return EVENTS.get();
    }

    /**
     * Returns the {@code federation} section.
     *
     * @return The section.
     */
    public static FederationConfiguration getFederationConfiguration()
    {
        return FEDERATION.get();
    }

    /**
     * Returns the {@code capabilities} section.
     *
     * @return The section.
     */
    public static CapabilitiesConfiguration getCapabilitiesConfiguration()
    {
        return CAPABILITIES.get();
    }

    /**
     * Returns the {@code files} section.
     *
     * @return The section.
     */
    public static FilesConfiguration getFilesConfiguration()
    {
        return FILES.get();
    }

    /**
     * Returns the {@code pictures} section.
     *
     * @return The section.
     */
    public static PicturesConfiguration getPicturesConfiguration()
    {
        return PICTURES.get();
    }

    /**
     * Returns the {@code inbox} section.
     *
     * @return The section.
     */
    public static InboxConfiguration getInboxConfiguration()
    {
        return INBOX.get();
    }

    /**
     * Returns the {@code bots} section.
     *
     * @return The section.
     */
    public static BotsConfiguration getBotsConfiguration()
    {
        return BOTS.get();
    }

    /**
     * Returns the {@code management} section.
     *
     * @return The section.
     */
    public static ManagementConfiguration getManagementConfiguration()
    {
        return MANAGEMENT.get();
    }

    /**
     * Returns the {@code p2p} section.
     *
     * @return The section.
     */
    public static P2pConfiguration getP2pConfiguration()
    {
        return P2P.get();
    }

    /**
     * Returns the {@code notifications} section.
     *
     * @return The section.
     */
    public static NotificationsConfiguration getNotificationsConfiguration()
    {
        return NOTIFICATIONS.get();
    }

    /**
     * Returns the {@code plugins} section.
     *
     * @return The section.
     */
    public static PluginsConfiguration getPluginsConfiguration()
    {
        return PLUGINS.get();
    }

    /**
     * A configuration section, loaded once on first use and reset when the configuration is reloaded. Reads after the
     * first load take no lock.
     *
     * @param <T> The section type.
     */
    private static final class Section<T>
    {
        private final Supplier<T> loader;
        private volatile T value;

        /**
         * Creates and registers a section.
         *
         * @param loader Loads the section from the settings.
         */
        private Section(Supplier<T> loader)
        {
            this.loader = loader;
            SECTIONS.add(this);
        }

        /**
         * Returns the section, loading it if needed.
         *
         * @return The section.
         */
        private T get()
        {
            T current = this.value;
            if(current == null)
            {
                synchronized(this)
                {
                    current = this.value;
                    if(current == null)
                    {
                        current = this.loader.get();
                        this.value = current;
                    }
                }
            }

            return current;
        }

        /**
         * Forgets the loaded section.
         */
        private void reset()
        {
            this.value = null;
        }
    }
}
