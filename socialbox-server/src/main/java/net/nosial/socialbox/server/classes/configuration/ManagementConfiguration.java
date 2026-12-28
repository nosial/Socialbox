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

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.classes.Configuration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The {@code management} section. It names the administrators of this server and how
 * strongly their sessions must have signed in. Only addresses of this server's own domain count, because no server can
 * vouch for a session of another domain's account, so entries of other domains, bots, hosts and reserved names are
 * ignored with a warning.
 *
 * @param administrators The usernames of the administrators, lowercase.
 * @param requirePassword Whether an administrator's session must have signed in with the account's password.
 * @param requireOtp Whether an administrator's session must have signed in with the account's one-time password.
 * @param hostSignIn Whether the host itself may sign in with its key, as the server's operator. Off by default, since the key would then manage the server from anywhere.
 * @param hostManagement Whether the operator may use the management function set.
 * @param hostBots Whether the operator may create and manage bots of the server itself, where the bots function set runs.
 */
public record ManagementConfiguration(Set<String> administrators, boolean requirePassword, boolean requireOtp, boolean hostSignIn, boolean hostManagement, boolean hostBots)
{
    private static final Logger log = LoggerFactory.getLogger(ManagementConfiguration.class);

    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static ManagementConfiguration load()
    {
        return new ManagementConfiguration(parse(Configuration.getList("management.administrators"), Configuration.getInstanceConfiguration().domain()),
                Configuration.getBoolean("management.require_password"), Configuration.getBoolean("management.require_otp"),
                Configuration.getBoolean("management.host_sign_in"), Configuration.getBoolean("management.host_management"),
                Configuration.getBoolean("management.host_bots"));
    }

    /**
     * Parses the configured administrators, keeping only accounts this server can vouch for.
     *
     * @param entries The configured addresses.
     * @param domain This server's domain.
     * @return The usernames, lowercase.
     */
    public static Set<String> parse(Iterable<String> entries, String domain)
    {
        Set<String> usernames = new LinkedHashSet<>();
        for(String entry : entries)
        {
            PeerAddress address = PeerAddress.isValid(entry.strip()) ? PeerAddress.parse(entry.strip()) : null;
            if(address == null || !address.domain().equals(domain.toLowerCase(Locale.ROOT)) || address.isHost() || address.isBot() || address.isReserved())
            {
                log.warn("Ignoring management administrator '{}', which is not an account of {}", entry, domain);
                continue;
            }

            usernames.add(address.username());
        }

        return Set.copyOf(usernames);
    }
}
