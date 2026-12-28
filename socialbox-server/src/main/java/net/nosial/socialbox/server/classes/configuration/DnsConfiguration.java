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

import net.nosial.socialbox.server.classes.Configuration;

import java.util.Map;

/**
 * The {@code dns} section.
 *
 * @param server The nameserver ({@code host[:port]}) used to resolve other domains, empty for the system's.
 * @param mocks Records used instead of DNS for the given domains (testing only).
 */
public record DnsConfiguration(String server, Map<String, String> mocks)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static DnsConfiguration load()
    {
        return new DnsConfiguration(Configuration.getString("dns.server"), Configuration.getDnsMocks());
    }
}
