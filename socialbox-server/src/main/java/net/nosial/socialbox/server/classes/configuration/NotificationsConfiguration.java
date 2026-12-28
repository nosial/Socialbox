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
 * The {@code notifications} section, which holds the local, unpublished settings of sending notifications. The
 * gathering window, the delay and the lifetime of notifications are protocol limits ({@code limits.notification*});
 * notifications themselves are inbox messages, received and stored like mail.
 *
 * @param interval How often pending notifications are checked, in ms.
 * @param maxDomainsInFlight The most remote domains notifications are delivered to at once.
 */
public record NotificationsConfiguration(long interval, int maxDomainsInFlight)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static NotificationsConfiguration load()
    {
        return new NotificationsConfiguration(Configuration.getLong("notifications.interval", 100, 600_000),
                Configuration.getInt("notifications.max_domains_in_flight", 1, Integer.MAX_VALUE));
    }
}
