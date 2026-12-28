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

package net.nosial.socialbox.exceptions;

import net.nosial.socialbox.enums.StandardError;

/**
 * A standard error answering one RPC call, read from inside the sealed response.
 */
public class RpcException extends SocialboxException
{
    private final String method;

    /**
     * Creates an RPC error.
     *
     * @param error The code.
     * @param message The message.
     * @param data Structured data, may be null.
     * @param method The method that was called, may be null.
     */
    public RpcException(StandardError error, String message, Object data, String method)
    {
        super(error, message, data);
        this.method = method;
    }

    /**
     * Returns the method whose call failed.
     *
     * @return The method name, or null.
     */
    public String getMethod()
    {
        return this.method;
    }
}
