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

package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.enums.InvitationPolicy;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.interfaces.LimitInterface;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.enums.SettingType;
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
     * Loads the limits, each from the section of its topic.
     *
     * @return The limits.
     */
    public static LimitsConfiguration load()
    {
        Map<LimitInterface, Long> values = new HashMap<>();
        RegistrationConfiguration registration = Configuration.getRegistrationConfiguration();
        for(ServerProperty property : ServerProperty.values())
        {
            values.put(property, switch(property)
            {
                case REGISTRATION -> registration.enabled() ? 1L : 0L;
                case REGISTRATION_INVITATION -> registration.invited() ? 1L : 0L;
                case MEMBER_INVITATIONS -> registration.invited() && registration.invitations() == InvitationPolicy.EVERYONE ? 1L : 0L;
                case BOARDS_REMOTE_CREATE -> remoteCreate(FunctionSet.BOARDS, property);
                case CHATS_REMOTE_CREATE -> remoteCreate(FunctionSet.CHATS, property);
                case P2P_THIRD_PARTY_RELAY -> Configuration.getP2pConfiguration().usesTurnApi() ? 1L : configured(property);
                default -> configured(property);
            });
        }

        for(ServerLimit limit : ServerLimit.values())
        {
            values.put(limit, Configuration.getLong(limit.getKey(), limit.getMinimum(), limit.getMaximum()));
        }

        if(values.get(ServerProperty.MAX_FILE_SIZE) > values.get(ServerLimit.FILES_MAX_BYTES))
        {
            log.warn("files.max_file_size is larger than files.max_bytes, so no account could store such a file; using {}",
                    SettingType.SIZE.format(values.get(ServerLimit.FILES_MAX_BYTES)));
            values.put(ServerProperty.MAX_FILE_SIZE, values.get(ServerLimit.FILES_MAX_BYTES));
        }

        return new LimitsConfiguration(values);
    }

    /**
     * Returns the setting an advertised property is read from.
     *
     * @param property The property.
     * @return The setting, null for a property that follows from other settings.
     */
    public static String getKey(ServerProperty property)
    {
        return switch(property)
        {
            case MAX_FILE_SIZE -> "files.max_file_size";
            case MAX_TRANSFERS -> "files.max_transfers";
            case SESSION_LIFETIME -> "accounts.session_lifetime";
            case P2P_MAX_PARTICIPANTS -> "p2p.max_participants";
            case P2P_THIRD_PARTY_RELAY -> "p2p.third_party_relay";
            case IMPORTS -> "registration.imports";
            case BOARDS_REMOTE_CREATE -> "boards.remote_create";
            case CHATS_REMOTE_CREATE -> "chats.remote_create";
            case PRIVATE_SPACES -> "spaces.private_spaces";
            case REGISTRATION, REGISTRATION_INVITATION, MEMBER_INVITATIONS -> null;
        };
    }

    private static long configured(ServerProperty property)
    {
        String key = getKey(property);
        return property.isBoolean() ? (Configuration.getBoolean(key) ? 1L : 0L) : Configuration.getLong(key, property.getMinimum(), property.getMaximum());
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
     * envelope (a page keeps at least one item, which is about a quarter of the frame).
     *
     * @return The budget in bytes.
     */
    public long getPageBytes()
    {
        return ProtocolConstant.MAX_FRAME_SIZE.getValue() / 2;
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
    private static long remoteCreate(FunctionSet set, ServerProperty property)
    {
        return Configuration.getCapabilitiesConfiguration().isEnabled(set) ? configured(property) : 0L;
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
     * Returns the page size of a listing, which is the requested size within 1 and {@code max_page},
     * or {@code max_page} if none was requested. Every listing pages by this one limit.
     *
     * @param limit The requested size, may be null.
     * @return The page size.
     */
    public int pageSize(Integer limit)
    {
        int max = ProtocolConstant.MAX_PAGE.getInt();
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
     * Returns the default of every limit read from the configuration.
     *
     * @return The defaults by setting, written with their units.
     */
    public static Map<String, Object> defaults()
    {
        Map<String, Object> defaults = new HashMap<>();
        for(ServerProperty property : ServerProperty.values())
        {
            String key = getKey(property);
            if(key != null)
            {
                defaults.put(key, switch(property)
                {
                    case MAX_FILE_SIZE -> SettingType.SIZE.format(property.getDefault());
                    case SESSION_LIFETIME -> SettingType.TIME.format(property.getDefault());
                    default -> property.toAdvertised(property.getDefault());
                });
            }
        }

        for(ServerLimit limit : ServerLimit.values())
        {
            defaults.put(limit.getKey(), limit.getType() == SettingType.NUMBER ? (Object) limit.getDefault() : limit.getType().format(limit.getDefault()));
        }

        return defaults;
    }
}
