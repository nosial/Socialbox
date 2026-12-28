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
 * The {@code updates} section, which sets how sessions learn of changes: the event journal, requests that wait for
 * pushes, and the empty push messages that wake devices.
 *
 * @param retention How long events are kept, in milliseconds. A client whose cursor is older must reload its state.
 * @param maxWait The longest an HTTP request may wait for the session's pushes ({@code Socialbox-Wait}), in milliseconds.
 * @param pushEnabled Whether devices that are not connected are woken by push messages.
 * @param pushMinInterval The shortest time between two wakes of one session with the same urgency, in milliseconds.
 */
public record UpdatesConfiguration(long retention, long maxWait, boolean pushEnabled, long pushMinInterval)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static UpdatesConfiguration load()
    {
        return new UpdatesConfiguration(Configuration.getLong("updates.retention", 3_600_000, 3_650L * 86_400_000),
                Configuration.getLong("updates.max_wait", 0, 120_000), Configuration.getBoolean("updates.push_enabled"),
                Configuration.getLong("updates.push_min_interval", 5_000, 3_600_000));
    }
}
