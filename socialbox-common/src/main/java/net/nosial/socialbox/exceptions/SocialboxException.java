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

import java.util.Map;

public class SocialboxException extends RuntimeException
{
    public static final String RETRY_AFTER = "retry_after";

    private final StandardError error;
    private final Object data;

    /**
     * Creates a new exception.
     *
     * @param error The standard error.
     * @param message The error message.
     */
    public SocialboxException(StandardError error, String message)
    {
        this(error, message, null, null);
    }

    /**
     * Creates a new exception with a cause.
     *
     * @param error The standard error.
     * @param message The error message.
     * @param cause The cause.
     */
    public SocialboxException(StandardError error, String message, Throwable cause)
    {
        this(error, message, null, cause);
    }

    /**
     * Creates a new exception with structured data.
     *
     * @param error The standard error.
     * @param message The error message.
     * @param data Structured data describing the error.
     */
    public SocialboxException(StandardError error, String message, Object data)
    {
        this(error, message, data, null);
    }

    /**
     * Creates a new exception with structured data and a cause.
     *
     * @param error The standard error.
     * @param message The error message.
     * @param data Optional structured data describing the error.
     * @param cause The cause, may be null.
     */
    public SocialboxException(StandardError error, String message, Object data, Throwable cause)
    {
        super(message, cause);
        this.error = error == null ? StandardError.UNKNOWN : error;
        this.data = data;
    }

    /**
     * Returns the standard error.
     *
     * @return The standard error.
     */
    public StandardError getError()
    {
        return this.error;
    }

    /**
     * Returns whether this error has the given code.
     *
     * @param error The code to compare with.
     * @return True if it matches.
     */
    public boolean is(StandardError error)
    {
        return this.error == error;
    }

    /**
     * Returns the structured error data, if any.
     *
     * @return The error data or null.
     */
    public Object getData()
    {
        return this.data;
    }

    /**
     * Returns one value of the structured data when the data is a map.
     *
     * @param name The key.
     * @return The value, or null.
     */
    public Object getData(String name)
    {
        return this.data instanceof Map<?, ?> map ? map.get(name) : null;
    }

    /**
     * Returns how long to wait before trying again, when the error says ({@code retry_after} in its data).
     *
     * @return Seconds, or null.
     */
    public Long getRetryAfter()
    {
        return this.getData(RETRY_AFTER) instanceof Number number ? number.longValue() : null;
    }

    /**
     * Returns whether the failure was in the request itself rather than in one of its calls or locally.
     *
     * @return True for a transport error.
     */
    public boolean isTransport()
    {
        return false;
    }

    /**
     * Shorthand for an {@link StandardError#INTERNAL_SERVER_ERROR}: an unexpected failure on this side.
     *
     * @param message The message.
     * @param cause The cause.
     * @return The exception.
     */
    public static SocialboxException internal(String message, Throwable cause)
    {
        return new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, message, cause);
    }

    /**
     * Shorthand for a refused limit or quota, carrying the limit so callers learn it.
     *
     * @param error {@link StandardError#LIMIT_EXCEEDED} or {@link StandardError#QUOTA_EXCEEDED}.
     * @param message The message.
     * @param limit The configured limit.
     * @return The exception.
     */
    public static SocialboxException limit(StandardError error, String message, long limit)
    {
        return new SocialboxException(error, message, Map.of("limit", limit));
    }
}
