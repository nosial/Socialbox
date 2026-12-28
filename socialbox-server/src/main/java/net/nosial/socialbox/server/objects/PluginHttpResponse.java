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

import java.util.Map;

/**
 * A plugin's answer to an HTTP request.
 *
 * @param status The HTTP status.
 * @param contentType The content type.
 * @param body The body, may be empty.
 * @param headers Further response headers, such as {@code Cache-Control}, may be empty.
 */
public record PluginHttpResponse(int status, String contentType, byte[] body, Map<String, String> headers)
{
    public PluginHttpResponse
    {
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }

    /**
     * Creates an answer without further headers.
     *
     * @param status The HTTP status.
     * @param contentType The content type.
     * @param body The body, may be empty.
     */
    public PluginHttpResponse(int status, String contentType, byte[] body)
    {
        this(status, contentType, body, null);
    }
}
