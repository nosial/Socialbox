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

/**
 * A local failure of cryptography or decoding: a seal that does not open (wrong key, wrong password, altered bytes), a
 * key or signature of the wrong shape, data that does not decode. It is not a protocol error and never crosses the
 * wire: a server that meets one on a client's input answers that call with a standard error instead.
 */
public class CryptographyException extends RuntimeException
{
    /**
     * Creates the exception.
     *
     * @param message What failed.
     */
    public CryptographyException(String message)
    {
        super(message);
    }

    /**
     * Creates the exception with a cause.
     *
     * @param message What failed.
     * @param cause The cause.
     */
    public CryptographyException(String message, Throwable cause)
    {
        super(message, cause);
    }
}
