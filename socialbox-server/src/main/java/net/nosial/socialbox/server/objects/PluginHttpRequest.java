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

package net.nosial.socialbox.server.objects;

import java.net.InetAddress;
import java.util.Map;

/**
 * An HTTP request to a plugin's own path.
 *
 * @param method The HTTP method, GET or POST.
 * @param path The path after {@code /plugins/<plugin name>} or the root the plugin claimed, starting with a slash.
 * @param query The query string without the question mark, empty for none.
 * @param headers The request headers, names in lower case.
 * @param body The body, empty for none.
 * @param remote The client's address.
 */
public record PluginHttpRequest(String method, String path, String query, Map<String, String> headers, byte[] body, InetAddress remote)
{
}
