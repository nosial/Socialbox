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

package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;

/**
 * An administrator of a server.
 *
 * @param address The local account, or the server's host.
 * @param permissions What it may do.
 * @param configured Whether the server's configuration makes it one, so nobody changes it over the protocol.
 * @param promotedBy Who promoted it last, null for a configured one.
 * @param created When it was first promoted, in milliseconds, 0 for a configured one.
 * @param updated When its permissions last changed, in milliseconds, 0 for a configured one.
 */
public record ManagementAdministrator(PeerAddress address, List<ManagementPermission> permissions, boolean configured, PeerAddress promotedBy, long created, long updated)
{
}
