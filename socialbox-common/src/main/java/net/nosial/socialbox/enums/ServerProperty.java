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

package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.LimitInterface;

import java.util.Map;
import java.util.TreeMap;

public enum ServerProperty implements LimitInterface
{
    /**
     * The largest file (plaintext bytes) the server stores, whatever it belongs to. No more than 512 GiB, since the chunk
     * index of a larger file may not fit in its last chunk.
     */
    MAX_FILE_SIZE(1024L * 1024, 512L * 1024 * 1024 * 1024, 16L * 1024 * 1024 * 1024),

    /**
     * The most data plane requests one account may have running at once, over all its sessions. Clients keep at most
     * this many chunk requests in flight to the server, however many transfers they run.
     */
    MAX_TRANSFERS(1, 1_024, 16),

    /**
     * How long an idle session lives. Never shorter than {@link ProtocolConstant#DEVICE_IDLE}.
     */
    SESSION_LIFETIME(7L * 24 * 3_600_000, 365L * 24 * 3_600_000, 14L * 24 * 3_600_000),

    /**
     * The most devices in one group call.
     */
    P2P_MAX_PARTICIPANTS(2, 10_000, 200),

    /**
     * Whether a third party runs the STUN or TURN servers the server hands its accounts, so it sees the addresses and
     * traffic of calls that use them, but never their content.
     */
    P2P_THIRD_PARTY_RELAY(0, 1, 0, true),

    /**
     * Whether the server registers new accounts.
     */
    REGISTRATION(0, 1, 0, true),

    /**
     * Whether the server takes in accounts moving from another domain, whatever {@link #REGISTRATION} says.
     */
    IMPORTS(0, 1, 1, true),

    /**
     * Whether accounts of other domains may create community boards on the server ({@code boards}), so a
     * server with registration off can still host boards for everyone else.
     */
    BOARDS_REMOTE_CREATE(0, 1, 0, true),

    /**
     * Whether accounts of other domains may create public group chats on the server ({@code chats}). Private
     * spaces are created from anonymous sessions, so no server can tell whose they are.
     */
    CHATS_REMOTE_CREATE(0, 1, 0, true),

    /**
     * Whether the server registers accounts that answer with an invitation code while registration is off
     */
    REGISTRATION_INVITATION(0, 1, 0, true),

    /**
     * Whether private boards and private group chats may be created on the server or moved to it
     */
    PRIVATE_SPACES(0, 1, 1, true),

    /**
     * Whether every account may create invitation codes while registration is off. The operator always
     * may, and administrators may when the configuration says so.
     */
    MEMBER_INVITATIONS(0, 1, 0, true);

    private final long minimum;
    private final long maximum;
    private final long defaultValue;
    private final boolean bool;

    /**
     * Creates a numeric server property with the specified minimum, maximum, and default value.
     *
     * @param minimum The minimum permitted value.
     * @param maximum The maximum permitted value.
     * @param defaultValue The default value.
     */
    ServerProperty(long minimum, long maximum, long defaultValue)
    {
        this(minimum, maximum, defaultValue, false);
    }

    /**
     * Creates a server property with the specified minimum, maximum, default value, and boolean flag.
     *
     * @param minimum the minimum permitted value
     * @param maximum the maximum permitted value
     * @param defaultValue the default value
     * @param bool whether this property represents a boolean value
     */
    ServerProperty(long minimum, long maximum, long defaultValue, boolean bool)
    {
        this.minimum = minimum;
        this.maximum = maximum;
        this.defaultValue = defaultValue;
        this.bool = bool;
    }

    @Override
    public long getMinimum()
    {
        return this.minimum;
    }

    @Override
    public long getMaximum()
    {
        return this.maximum;
    }

    @Override
    public long getDefault()
    {
        return this.defaultValue;
    }

    /**
     * Returns whether the property is a boolean.
     *
     * @return True for a boolean.
     */
    public boolean isBoolean()
    {
        return this.bool;
    }

    /**
     * Returns the advertised form of a value: a boolean for boolean properties, else the number.
     *
     * @param value The value.
     * @return The advertised value.
     */
    public Object toAdvertised(long value)
    {
        return this.bool ? (Object) (value != 0) : (Object) value;
    }

    /**
     * Returns every property's default, as advertised.
     *
     * @return The defaults by name.
     */
    public static Map<String, Object> defaults()
    {
        Map<String, Object> defaults = new TreeMap<>();
        for(ServerProperty property : values())
        {
            defaults.put(property.getName(), property.toAdvertised(property.defaultValue));
        }

        return defaults;
    }
}
