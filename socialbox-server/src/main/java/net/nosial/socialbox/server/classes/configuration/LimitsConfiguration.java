package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.enums.InvitationPolicy;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.interfaces.LimitInterface;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.enums.ServerLimit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

public final class LimitsConfiguration
{
    private static final Logger log = LoggerFactory.getLogger(LimitsConfiguration.class);

    private final Map<LimitInterface, Long> values;
    private final Map<String, Object> properties;

    /**
     * Creates a limits configuration from the supplied limit values and derives the advertised server properties.
     *
     * @param values The configured limit values keyed by limit.
     */
    private LimitsConfiguration(Map<LimitInterface, Long> values)
    {
        this.values = Collections.unmodifiableMap(values);
        Map<String, Object> advertised = new TreeMap<>();
        for(ServerProperty property : ServerProperty.values())
        {
            advertised.put(property.getName(), property.toAdvertised(values.get(property)));
        }

        this.properties = Collections.unmodifiableMap(advertised);
    }

    /**
     * Loads the limits from the configuration.
     *
     * @return The limits.
     */
    public static LimitsConfiguration load()
    {
        Map<LimitInterface, Long> values = new HashMap<>();
        for(ServerProperty property : ServerProperty.values())
        {
            switch(property)
            {
                case REGISTRATION ->
                {
                    values.put(property, Configuration.getRegistrationConfiguration().enabled() ? 1L : 0L);
                    continue;
                }
                case REGISTRATION_INVITATION ->
                {
                    values.put(property, Configuration.getRegistrationConfiguration().invited() ? 1L : 0L);
                    continue;
                }
                case MEMBER_INVITATIONS ->
                {
                    RegistrationConfiguration registration = Configuration.getRegistrationConfiguration();
                    values.put(property, registration.invited() && registration.invitations() == InvitationPolicy.EVERYONE ? 1L : 0L);
                    continue;
                }
                case IMPORTS ->
                {
                    RegistrationConfiguration registration = Configuration.getRegistrationConfiguration();
                    values.put(property, registration.enabled() || registration.invited() ? configured(property) : 0L);
                    continue;
                }
                case BOARDS_REMOTE_CREATE ->
                {
                    values.put(property, remoteCreate(FunctionSet.BOARDS, "boards.remote_create"));
                    continue;
                }
                case CHATS_REMOTE_CREATE ->
                {
                    values.put(property, remoteCreate(FunctionSet.CHATS, "chats.remote_create"));
                    continue;
                }
                case P2P_THIRD_PARTY_RELAY ->
                {
                    values.put(property, Configuration.getP2pConfiguration().usesTurnApi() ? 1L : configured(property));
                    continue;
                }
                default ->
                {
                }
            }

            values.put(property, configured(property));
        }

        for(ServerLimit limit : ServerLimit.values())
        {
            values.put(limit, configured(limit));
        }

        long frame = values.get(ServerProperty.MAX_FRAME_SIZE);
        if(values.get(ServerProperty.MAX_CONTENT_SIZE) > frame / 4)
        {
            long value = ServerProperty.MAX_CONTENT_SIZE.clamp(frame / 4);
            log.warn("limits.max_content_size must be at most a quarter of max_frame_size; using {}", value);
            values.put(ServerProperty.MAX_CONTENT_SIZE, value);
        }

        if(values.get(ServerProperty.MAX_PICTURE_SIZE) > frame / 4)
        {
            long value = ServerProperty.MAX_PICTURE_SIZE.clamp(frame / 4);
            log.warn("limits.max_picture_size must be at most a quarter of max_frame_size; using {}", value);
            values.put(ServerProperty.MAX_PICTURE_SIZE, value);
        }

        if(values.get(ServerProperty.MAX_FILE_SIZE) > values.get(ServerLimit.FILES_MAX_BYTES))
        {
            log.warn("limits.max_file_size exceeds files_max_bytes; using {}", values.get(ServerLimit.FILES_MAX_BYTES));
            values.put(ServerProperty.MAX_FILE_SIZE, values.get(ServerLimit.FILES_MAX_BYTES));
        }

        return new LimitsConfiguration(values);
    }

    /**
     * Reads one configured value and clamps it.
     *
     * @param limit The limit.
     * @return The value.
     */
    private static long configured(LimitInterface limit)
    {
        long configured = Configuration.getLong("limits." + limit.getName());
        long value = limit.clamp(configured);
        if(value != configured)
        {
            log.warn("limits.{} = {} is outside the bounds [{}, {}]; using {}", limit.getName(), configured, limit.getMinimum(), limit.getMaximum(), value);
        }

        return value;
    }

    /**
     * Returns a limit's value, which is a property's or policy limit's configured value, or a constant's value.
     *
     * @param limit The limit.
     * @return The value.
     */
    public long get(LimitInterface limit)
    {
        if(limit instanceof ProtocolConstant constant)
        {
            return constant.getValue();
        }

        return this.values.get(limit);
    }

    /**
     * Returns the most bytes of content one page carries: half the frame limit, so an answer always fits in one
     * envelope (a page keeps at least one item, which is at most a quarter of the frame).
     *
     * @return The budget in bytes.
     */
    public long getPageBytes()
    {
        return this.get(ServerProperty.MAX_FRAME_SIZE) / 2;
    }

    /**
     * Returns whether a boolean property is on.
     *
     * @param property The property.
     * @return True if it is on.
     */
    public boolean getFlag(ServerProperty property)
    {
        return this.get(property) != 0;
    }

    /**
     * Returns a remote-creation switch, off whenever its function set is.
     */
    private static long remoteCreate(FunctionSet set, String key)
    {
        return Configuration.getCapabilitiesConfiguration().isEnabled(set) && Configuration.getBoolean(key) ? 1L : 0L;
    }

    /**
     * Returns a limit's value as an int.
     *
     * @param limit The limit.
     * @return The value, capped at {@link Integer#MAX_VALUE}.
     */
    public int getInt(LimitInterface limit)
    {
        return (int) Math.min(Integer.MAX_VALUE, this.get(limit));
    }

    /**
     * Returns the page size of a listing, which is the requested size within 1 and the advertised {@code max_page},
     * or {@code max_page} if none was requested. Every listing pages by this one limit.
     *
     * @param limit The requested size, may be null.
     * @return The page size.
     */
    public int pageSize(Integer limit)
    {
        int max = this.getInt(ServerProperty.MAX_PAGE);
        return limit == null ? max : Math.clamp(limit, 1, max);
    }

    /**
     * Returns the advertised properties by name.
     *
     * @return The properties.
     */
    public Map<String, Object> properties()
    {
        return this.properties;
    }

    /**
     * Returns the configuration defaults of every configurable limit.
     *
     * @return The defaults keyed {@code limits.<name>}.
     */
    public static Map<String, Object> defaults()
    {
        Map<String, Object> defaults = new HashMap<>();
        for(ServerProperty property : ServerProperty.values())
        {
            if(property == ServerProperty.REGISTRATION || property == ServerProperty.REGISTRATION_INVITATION)
            {
                continue;
            }

            defaults.put("limits." + property.getName(), property.getDefault());
        }

        for(ServerLimit limit : ServerLimit.values())
        {
            defaults.put("limits." + limit.getName(), limit.getDefault());
        }

        return defaults;
    }
}
