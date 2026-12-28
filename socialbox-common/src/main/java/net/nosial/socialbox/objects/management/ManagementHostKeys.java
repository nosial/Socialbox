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

import net.nosial.socialbox.objects.server.HostKeyFingerprint;

import java.util.List;

/**
 * The host keys of another domain, for an administrator deciding whether to accept new ones.
 *
 * @param domain The domain.
 * @param known The keys the server knows for it, empty if it never met the domain.
 * @param published The keys its DNS record publishes now.
 */
public record ManagementHostKeys(String domain, List<HostKeyFingerprint> known, List<HostKeyFingerprint> published)
{
}
