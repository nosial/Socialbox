/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.server.enums.InvitationPolicy;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.server.enums.SettingType;
import net.nosial.socialbox.server.classes.configuration.AccountsConfiguration;
import net.nosial.socialbox.server.classes.configuration.BotsConfiguration;
import net.nosial.socialbox.server.classes.configuration.DocumentsConfiguration;
import net.nosial.socialbox.server.classes.configuration.MaintenanceConfiguration;
import net.nosial.socialbox.server.classes.configuration.UpdatesConfiguration;
import net.nosial.socialbox.server.classes.configuration.ManagementConfiguration;
import net.nosial.socialbox.server.classes.configuration.P2pConfiguration;
import net.nosial.socialbox.server.classes.configuration.CacheConfiguration;
import net.nosial.socialbox.server.classes.configuration.CryptographyConfiguration;
import net.nosial.socialbox.server.classes.configuration.DatabaseConfiguration;
import net.nosial.socialbox.server.classes.configuration.DnsConfiguration;
import net.nosial.socialbox.server.classes.configuration.CapabilitiesConfiguration;
import net.nosial.socialbox.server.classes.configuration.FilesConfiguration;
import net.nosial.socialbox.server.classes.configuration.InboxConfiguration;
import net.nosial.socialbox.server.classes.configuration.FederationConfiguration;
import net.nosial.socialbox.server.classes.configuration.InstanceConfiguration;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.classes.configuration.NotificationsConfiguration;
import net.nosial.socialbox.server.classes.configuration.PicturesConfiguration;
import net.nosial.socialbox.server.classes.configuration.PluginsConfiguration;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

public final class Configuration
{
    private static final Logger log = LoggerFactory.getLogger(Configuration.class);

    public static final String CONFIG_PATH_ENVIRONMENT = "SB_CONFIG";
    public static final String DEFAULT_CONFIG_PATH = "/etc/socialbox/socialbox.yml";
    private static final String ENVIRONMENT_PREFIX = "SB_";
    private static final String PLUGIN_PREFIX = "plugins.";
    private static final Set<String> OTHER_VARIABLES = Set.of(CONFIG_PATH_ENVIRONMENT, "SB_LOG_LEVEL", "SB_LOG_LIBRARY_LEVEL");
    private static final List<Section<?>> SECTIONS = new ArrayList<>();
    private static final Section<InstanceConfiguration> INSTANCE = new Section<>(InstanceConfiguration::load);
    private static final Section<TransportConfiguration> TRANSPORT = new Section<>(TransportConfiguration::load);
    private static final Section<CryptographyConfiguration> CRYPTOGRAPHY = new Section<>(CryptographyConfiguration::load);
    private static final Section<DatabaseConfiguration> DATABASE = new Section<>(DatabaseConfiguration::load);
    private static final Section<CacheConfiguration> CACHE = new Section<>(CacheConfiguration::load);
    private static final Section<RegistrationConfiguration> REGISTRATION = new Section<>(RegistrationConfiguration::load);
    private static final Section<AccountsConfiguration> ACCOUNTS = new Section<>(AccountsConfiguration::load);
    private static final Section<LimitsConfiguration> LIMITS = new Section<>(LimitsConfiguration::load);
    private static final Section<RateLimitsConfiguration> RATE_LIMITS = new Section<>(RateLimitsConfiguration::load);
    private static final Section<DnsConfiguration> DNS = new Section<>(DnsConfiguration::load);
    private static final Section<UpdatesConfiguration> UPDATES = new Section<>(UpdatesConfiguration::load);
    private static final Section<DocumentsConfiguration> DOCUMENTS = new Section<>(DocumentsConfiguration::load);
    private static final Section<MaintenanceConfiguration> MAINTENANCE = new Section<>(MaintenanceConfiguration::load);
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
    private static volatile Map<String, Object> overrides = Map.of();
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
     * @throws IllegalStateException If a setting does not exist or holds a value it cannot; the message names them all.
     */
    public static synchronized void initialize(Path path)
    {
        initialize(path, System.getenv());
    }

    /**
     * Loads the configuration from a file and the variables of an environment.
     *
     * @param path The configuration file.
     * @param environment The environment.
     */
    static synchronized void initialize(Path path, Map<String, String> environment)
    {
        Map<String, Object> loaded = defaults();
        Map<String, SettingType> types = new HashMap<>();
        loaded.forEach((key, value) -> types.put(key, SettingType.of(value)));
        loaded.replaceAll((key, value) -> types.get(key).parse(value));
        Map<String, String> mocks = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        if(Files.isRegularFile(path))
        {
            read(path, mocks).forEach((key, value) -> apply(key, key, value, types, loaded, problems));
        }
        else
        {
            log.warn("Configuration file {} not found, using defaults and environment variables", path);
        }

        applyEnvironment(environment, types, loaded, problems);
        if(!problems.isEmpty())
        {
            throw new IllegalStateException("The configuration has " + problems.size() + " problem(s):\n  " + String.join("\n  ", problems));
        }

        values = Collections.unmodifiableMap(loaded);
        dnsMocks = Collections.unmodifiableMap(mocks);
        overrides = Map.of();
        SECTIONS.forEach(Section::reset);
        initialized = true;
    }

    /**
     * Loads every section, so a value the server cannot run with is found before anything starts.
     *
     * @throws IllegalStateException If a section cannot be loaded.
     */
    public static void loadAll()
    {
        if(!initialized)
        {
            initialize();
        }

        SECTIONS.forEach(Section::get);
    }

    /**
     * Reads a configuration file into settings.
     *
     * @param path The file.
     * @param mocks The map to put its DNS mocks into.
     * @return The settings it names, as written.
     */
    static Map<String, Object> read(Path path, Map<String, String> mocks)
    {
        Map<String, Object> settings = new LinkedHashMap<>();
        try
        {
            // YAML (JSON is a subset of it, so a .json file reads too)
            Map<String, Object> file = new YAMLMapper().readValue(Files.readAllBytes(path), new TypeReference<>() {});
            if(file != null)
            {
                flatten("", file, settings, mocks);
            }
        }
        catch(IOException e)
        {
            throw new IllegalStateException("Failed to read the configuration file " + path, e);
        }

        return settings;
    }

    /**
     * Puts a configured value in place of the default, or notes what is wrong with it. The settings of a plugin
     * ({@code plugins.<name>.*}) are taken as they are, since only the plugin knows them. A problem never repeats the
     * value, which may be a secret.
     *
     * @param source Where the value came from, for the problem message.
     * @param key The setting.
     * @param value The value.
     * @param types The setting types.
     * @param loaded The map to put the parsed value into.
     * @param problems The list to add a problem message to.
     */
    private static void apply(String source, String key, Object value, Map<String, SettingType> types, Map<String, Object> loaded, List<String> problems)
    {
        SettingType type = types.get(key);
        if(type == null)
        {
            if(key.startsWith(PLUGIN_PREFIX) && key.indexOf('.', PLUGIN_PREFIX.length()) > 0)
            {
                loaded.put(key, value);
            }
            else
            {
                problems.add(source + " is not a setting");
            }

            return;
        }

        try
        {
            loaded.put(key, type.parse(value));
        }
        catch(IllegalArgumentException e)
        {
            problems.add(source + " " + e.getMessage());
        }
    }

    /**
     * Applies the environment variables that start with {@value #ENVIRONMENT_PREFIX} to the configuration, overriding
     * what was read from the file. A variable that does not name a setting is ignored, except for those that start with
     * {@code SB_PLUGINS_}, which are warned about.
     *
     * @param environment The environment.
     * @param types The setting types.
     * @param loaded The map to put the parsed values into.
     * @param problems The list to add a problem message to.
     */
    private static void applyEnvironment(Map<String, String> environment, Map<String, SettingType> types, Map<String, Object> loaded, List<String> problems)
    {
        Map<String, String> names = new HashMap<>();
        Set<String> sections = new HashSet<>();
        for(String key : types.keySet())
        {
            names.put(ENVIRONMENT_PREFIX + key.replace('.', '_').toUpperCase(Locale.ROOT), key);
            sections.add(ENVIRONMENT_PREFIX + key.substring(0, key.indexOf('.') + 1).replace('.', '_').toUpperCase(Locale.ROOT));
        }

        for(Map.Entry<String, String> variable : new TreeMap<>(environment).entrySet())
        {
            String name = variable.getKey();
            if(names.containsKey(name))
            {
                apply(name, names.get(name), variable.getValue(), types, loaded, problems);
            }
            else if(sections.stream().anyMatch(name::startsWith))
            {
                problems.add(name + " is not a setting");
            }
            else if(name.startsWith(ENVIRONMENT_PREFIX) && !OTHER_VARIABLES.contains(name))
            {
                log.warn("The environment variable {} is not a setting", name);
            }
        }
    }

    /**
     * Puts what administrators chose in place of the configured registration, until the configuration is read again.
     *
     * @param enabled Whether anyone may register, null for the configured choice.
     * @param invitations Who may create invitations, null for the configured choice.
     */
    public static synchronized void overrideRegistration(Boolean enabled, InvitationPolicy invitations)
    {
        Map<String, Object> chosen = new TreeMap<>();
        if(enabled != null)
        {
            chosen.put("registration.enabled", enabled);
        }

        if(invitations != null)
        {
            chosen.put("registration.invitations", invitations.getName());
        }

        overrides = Collections.unmodifiableMap(chosen);
        REGISTRATION.reset();
        LIMITS.reset();
    }

    /**
     * Returns whether administrators set registration in place of the configuration.
     *
     * @return True if they did.
     */
    public static boolean isRegistrationOverridden()
    {
        return !overrides.isEmpty();
    }

    /**
     * Flattens a nested configuration section into dotted property keys and stores non-null leaf values.
     * The {@code dns.mocks} section is handled specially by copying its entries into the DNS mocks map
     * instead of adding them to the settings.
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
     * Returns every setting with its default value, in the order of the example configuration. How a default is written
     * sets what the setting holds ({@link SettingType#of}). The limits come from {@link LimitsConfiguration#defaults()}.
     *
     * @return The defaults by setting.
     */
    static Map<String, Object> defaults()
    {
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("instance.domain", "");
        defaults.put("instance.name", "Socialbox");
        defaults.put("instance.description", "");
        defaults.put("instance.url", "");
        defaults.put("instance.location", "");
        defaults.put("instance.email", "");
        defaults.put("instance.accent_color", "");
        defaults.put("instance.picture", "");
        defaults.put("instance.display_internal_errors", false);

        defaults.put("cryptography.host_private_key", "");
        defaults.put("cryptography.host_key_expires", 0);
        defaults.put("cryptography.additional_host_keys", List.of());
        defaults.put("cryptography.previous_host_private_keys", List.of());

        defaults.put("documents.path", "");

        defaults.put("transport.bind_address", "0.0.0.0");
        defaults.put("transport.port", 0);
        defaults.put("transport.public_host", "");
        defaults.put("transport.public_port", 0);
        defaults.put("transport.public_tls", false);
        defaults.put("transport.tls_certificate", "");
        defaults.put("transport.tls_private_key", "");
        defaults.put("transport.tcp_enabled", true);
        defaults.put("transport.websocket_enabled", true);
        defaults.put("transport.http_enabled", true);
        defaults.put("transport.h3_enabled", true);
        defaults.put("transport.trusted_proxies", List.of());
        defaults.put("transport.max_connections", 65_536);
        defaults.put("transport.max_connections_per_address", 64);
        defaults.put("transport.max_connections_per_peer", 20_000);
        defaults.put("transport.max_requests", 4_096);
        defaults.put("transport.max_in_flight", 64);
        defaults.put("transport.admission_wait", "2s");
        defaults.put("transport.sniff_timeout", "10s");
        defaults.put("transport.idle_timeout", "5m");
        defaults.put("transport.write_stall_timeout", "30s");

        defaults.put("dns.server", "");

        defaults.put("federation.allow_private_addresses", false);
        defaults.put("federation.max_clients", 1_024);
        defaults.put("federation.client_idle_timeout", "10m");
        defaults.put("federation.connections_per_peer", 4);
        defaults.put("federation.max_calls_per_peer", 192);
        defaults.put("federation.call_wait", "10s");
        defaults.put("federation.outbound_per_minute", 120_000);
        defaults.put("federation.delivery_interval", "5s");
        defaults.put("federation.max_domains_in_flight", 64);
        defaults.put("federation.standing_cache", "30s");
        defaults.put("federation.max_remote_log_entries", 100_000);
        defaults.put("federation.replay_per_minute", 20_000);

        defaults.put("database.host", "127.0.0.1");
        defaults.put("database.port", 3306);
        defaults.put("database.username", "socialbox");
        defaults.put("database.password", DatabaseConfiguration.DEFAULT_PASSWORD);
        defaults.put("database.name", "socialbox");
        defaults.put("database.tls", false);
        defaults.put("database.tls_certificate", "");
        defaults.put("database.pool_size", 64);
        defaults.put("database.connection_timeout", "5s");

        defaults.put("store.path", "/var/lib/socialbox/store");
        defaults.put("store.memory_budget", "256MB");
        defaults.put("store.inline_max", "4KB");
        defaults.put("store.durability", "group");
        defaults.put("store.commit_delay", "2ms");
        defaults.put("store.snapshot_interval", "10m");

        defaults.put("cache.enabled", true);
        defaults.put("cache.ttl", "5m");
        defaults.put("cache.max_size", 100_000);

        defaults.put("maintenance.interval", "10m");

        defaults.put("registration.enabled", true);
        defaults.put("registration.invitations", "operator");
        defaults.put("registration.accept_terms_of_service", true);
        defaults.put("registration.accept_privacy_policy", true);
        defaults.put("registration.accept_community_guidelines", true);
        defaults.put("registration.required_fields", List.of("DISPLAY_NAME"));
        defaults.put("registration.password_required", false);
        defaults.put("registration.otp_required", false);
        defaults.put("registration.pow_bits", 0);
        defaults.put("registration.pending_timeout", "2m");

        defaults.put("accounts.sign_in", true);
        defaults.put("accounts.session_inactivity", "1d");
        defaults.put("accounts.remote_activity_renews", false);
        defaults.put("accounts.factor_max_failures", 10);
        defaults.put("accounts.factor_lockout", "15m");
        defaults.put("accounts.factor_max_lockout", "1d");

        defaults.put("management.administrators", List.of());
        defaults.put("management.require_password", true);
        defaults.put("management.require_otp", true);
        defaults.put("management.host_sign_in", false);
        defaults.put("management.host_management", true);
        defaults.put("management.host_bots", true);

        defaults.put("rate_limits.scale", 1.0);
        defaults.put("rate_limits.read_per_minute", 6_000);
        defaults.put("rate_limits.write_per_minute", 1_200);
        defaults.put("rate_limits.fanout_per_minute", 3_000);
        defaults.put("rate_limits.anonymous_per_minute", 1_200);
        defaults.put("rate_limits.peer_scale", 200);
        defaults.put("rate_limits.handshakes_per_minute", 1_200);
        defaults.put("rate_limits.anonymous_sessions_per_hour", 600);
        defaults.put("rate_limits.remote_sessions_per_minute", 120);
        defaults.put("rate_limits.registrations_per_hour", 20);
        defaults.put("rate_limits.refill_bits", 20);
        defaults.put("rate_limits.refills", 4);
        defaults.put("rate_limits.exempt_networks", List.of("127.0.0.0/8", "::1/128"));

        defaults.put("updates.retention", "14d");
        defaults.put("updates.max_wait", "25s");
        defaults.put("updates.push_enabled", true);
        defaults.put("updates.push_min_interval", "30s");

        defaults.put("notifications.interval", "5s");
        defaults.put("notifications.max_domains_in_flight", 32);

        defaults.put("capabilities.enabled", List.of("all"));

        defaults.put("pictures.enabled", true);
        defaults.put("pictures.djxl_path", "/usr/bin/djxl");
        defaults.put("pictures.prlimit_path", "/usr/bin/prlimit");
        defaults.put("pictures.work_path", "/var/lib/socialbox/pictures");
        defaults.put("pictures.max_decodes", 2);
        defaults.put("pictures.decode_timeout", "10s");
        defaults.put("pictures.decode_memory", "384MB");

        defaults.put("files.storage_path", "/var/lib/socialbox/files");
        defaults.put("files.max_transfers_per_address", 32);
        defaults.put("files.access_cache_ttl", "5s");

        defaults.put("inbox.tombstone_retention", "14d");
        defaults.put("inbox.max_origin_share", 25);
        defaults.put("inbox.inbound_per_domain_per_minute", 60_000);
        defaults.put("inbox.inbound_per_pair_per_hour", 600);
        defaults.put("inbox.inbound_bytes_per_pair_per_day", "256MB");
        defaults.put("inbox.requests_per_sender_per_day", 50);
        defaults.put("inbox.requests_per_pair_per_day", 3);
        defaults.put("inbox.invitations_per_pair_per_day", 20);
        defaults.put("inbox.notifications_per_pair_per_day", 500);

        defaults.put("p2p.stun_urls", List.of());
        defaults.put("p2p.turn_urls", List.of());
        defaults.put("p2p.turn_secret", "");
        defaults.put("p2p.turn_api_url", "");
        defaults.put("p2p.turn_api_token", "");
        defaults.put("p2p.turn_ttl", "1h");
        defaults.put("p2p.mailbox_max", 256);
        defaults.put("p2p.max_call_sessions_per_network", 8);
        defaults.put("p2p.max_call_sessions_per_account", 4);

        defaults.put("bots.max_per_account", 10);
        defaults.put("bots.features", List.of("all"));
        defaults.put("bots.rate_scale", 2.0);
        defaults.put("bots.remote_rate_scale", 1.0);
        defaults.put("bots.accept_remote", true);

        defaults.put("plugins.directory", "/opt/socialbox/plugins");
        defaults.put("plugins.enabled", List.of());

        defaults.putAll(LimitsConfiguration.defaults());
        return defaults;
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

        Object override = overrides.get(key);
        return override == null ? values.get(key) : override;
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
        return Math.toIntExact(Math.clamp(getLong(key), Integer.MIN_VALUE, Integer.MAX_VALUE));
    }

    /**
     * Returns an integer setting held within bounds.
     *
     * @param key The setting.
     * @param minimum The smallest value.
     * @param maximum The largest value.
     * @return The value, or the nearest bound, which is logged.
     */
    public static int getInt(String key, int minimum, int maximum)
    {
        return Math.toIntExact(getLong(key, minimum, maximum));
    }

    /**
     * Returns a whole number, a time in milliseconds or a size in bytes.
     *
     * @param key The setting.
     * @return The value, 0 if unset.
     * @throws IllegalStateException If a plugin's setting is not a number.
     */
    public static long getLong(String key)
    {
        if(get(key) instanceof Number number)
        {
            return number.longValue();
        }

        String text = getString(key);
        try
        {
            return text.isEmpty() ? 0 : Long.parseLong(text);
        }
        catch(NumberFormatException e)
        {
            throw new IllegalStateException(key + " must be a whole number", e);
        }
    }

    /**
     * Returns a whole number, a time in milliseconds or a size in bytes, held within bounds.
     *
     * @param key The setting.
     * @param minimum The smallest value.
     * @param maximum The largest value.
     * @return The value, or the nearest bound, which is logged.
     */
    public static long getLong(String key, long minimum, long maximum)
    {
        long configured = getLong(key);
        long value = Math.clamp(configured, minimum, maximum);
        if(value != configured)
        {
            SettingType type = SettingType.of(defaults().get(key));
            log.warn("{} must be between {} and {}; using {}", key, type.format(minimum), type.format(maximum), type.format(value));
        }

        return value;
    }

    /**
     * Returns a number that may have decimals, held within bounds.
     *
     * @param key The setting.
     * @param minimum The smallest value.
     * @param maximum The largest value.
     * @return The value, or the nearest bound, which is logged.
     */
    public static double getDouble(String key, double minimum, double maximum)
    {
        double configured = get(key) instanceof Number number ? number.doubleValue() : Double.parseDouble(getString(key));
        double value = Math.clamp(configured, minimum, maximum);
        if(value != configured)
        {
            log.warn("{} must be between {} and {}; using {}", key, minimum, maximum, value);
        }

        return value;
    }

    /**
     * Returns a list setting, given as a list or a comma separated text.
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
     * Returns the {@code accounts} section.
     *
     * @return The section.
     */
    public static AccountsConfiguration getAccountsConfiguration()
    {
        return ACCOUNTS.get();
    }

    /**
     * Returns the limits, which are read from the sections of their topics.
     *
     * @return The section.
     */
    public static LimitsConfiguration getLimitsConfiguration()
    {
        return LIMITS.get();
    }

    /**
     * Returns the {@code documents} section.
     *
     * @return The section.
     */
    public static DocumentsConfiguration getDocumentsConfiguration()
    {
        return DOCUMENTS.get();
    }

    /**
     * Returns the {@code maintenance} section.
     *
     * @return The section.
     */
    public static MaintenanceConfiguration getMaintenanceConfiguration()
    {
        return MAINTENANCE.get();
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
     * Returns the {@code updates} section.
     *
     * @return The section.
     */
    public static UpdatesConfiguration getUpdatesConfiguration()
    {
        return UPDATES.get();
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
            // A load under way read the old settings, so wait for it
            synchronized(this)
            {
                this.value = null;
            }
        }
    }
}
