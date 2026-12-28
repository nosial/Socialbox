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

/**
 * The {@code accounts} section, which sets how accounts sign in and how long their sessions last. How many sessions an
 * account has and how old a signed object may be are protocol constants, and the section's limits are in
 * {@link LimitsConfiguration}. No security or privacy guarantee depends on how long sessions last here, because a
 * session's real lifetime is enforced by the account's other sessions.
 *
 * @param signIn Whether existing accounts can sign in.
 * @param sessionInactivity How long anonymous sessions and sessions of other domains may do nothing before they end, in
 *                          milliseconds.
 * @param remoteActivityRenews Whether a standing asked for a session key (the session is in use on another server)
 *                             counts as use of that key here.
 * @param factorMaxFailures How many wrong answers in a row lock a second factor.
 * @param factorLockout How long the first lockout lasts, in milliseconds. Each further one lasts twice as long.
 * @param factorMaxLockout The longest lockout, in milliseconds.
 */
public record AccountsConfiguration(boolean signIn, long sessionInactivity, boolean remoteActivityRenews, int factorMaxFailures, long factorLockout,
                                    long factorMaxLockout)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static AccountsConfiguration load()
    {
        long lockout = Configuration.getLong("accounts.factor_lockout", 60_000, 86_400_000);
        return new AccountsConfiguration(Configuration.getBoolean("accounts.sign_in"),
                Configuration.getLong("accounts.session_inactivity", 60_000, 365L * 86_400_000), Configuration.getBoolean("accounts.remote_activity_renews"),
                Configuration.getInt("accounts.factor_max_failures", 3, 100), lockout,
                Configuration.getLong("accounts.factor_max_lockout", lockout, 30L * 86_400_000));
    }
}
